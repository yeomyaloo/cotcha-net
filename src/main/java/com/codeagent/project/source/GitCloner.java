package com.codeagent.project.source;

import lombok.extern.slf4j.Slf4j;
import org.eclipse.jgit.api.CloneCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 저장소를 얕게(최신 커밋 하나만) 클론한다.
 * 받은 코드는 읽기만 하므로 서브모듈은 받지 않고, 저장소 밖을 가리킬 수 있는 심볼릭 링크는 지운다.
 */
@Slf4j
public class GitCloner {

    public record CloneResult(String branch, String commitSha) {
    }

    private final int timeoutSeconds;
    private final long maxBytes;

    public GitCloner(int timeoutSeconds, long maxBytes) {
        this.timeoutSeconds = timeoutSeconds;
        this.maxBytes = maxBytes;
    }

    /**
     * @param url    검사를 마친 주소 ({@link GitUrlPolicy#validate})
     * @param branch 받을 브랜치. null이면 원격 저장소의 기본 브랜치
     * @param target 비어 있는(또는 없는) 디렉터리
     */
    public CloneResult cloneInto(String url, String branch, Path target) {
        return cloneInto(url, branch, target, null);
    }

    /**
     * @param subPath 받은 저장소 아래에서 실제로 분석할 하위 폴더(모노레포 등). null 이면 저장소 전체.
     *                크기 상한은 이 하위 폴더의 소스 바이트로 잰다.
     */
    public CloneResult cloneInto(String url, String branch, Path target, String subPath) {
        try {
            String branchRef = Constants.R_HEADS + (branch != null ? branch : defaultBranch(url));
            CloneCommand command = Git.cloneRepository()
                    .setURI(url)
                    .setDirectory(target.toFile())
                    .setDepth(1)
                    .setBranch(branchRef)
                    .setBranchesToClone(List.of(branchRef))
                    .setCloneSubmodules(false)
                    .setTimeout(timeoutSeconds);
            CloneResult result;
            try (Git git = command.call()) {
                var head = git.getRepository().resolve(Constants.HEAD);
                if (head == null) {
                    throw new IllegalArgumentException("브랜치를 찾을 수 없음: " + branchRef.substring(Constants.R_HEADS.length()));
                }
                result = new CloneResult(git.getRepository().getBranch(), head.name());
            }
            int removedLinks = removeSymbolicLinks(target);
            if (removedLinks > 0) {
                log.info("심볼릭 링크 {}개를 지움: {}", removedLinks, url);
            }
            // subPath 가 있으면 그 하위 폴더만 분석 대상이므로 크기도 거기서 잰다.
            Path analyzeRoot = resolveSubPath(target, subPath);
            // 상한은 디스크 전체가 아니라 엔진이 실제로 파싱할 "소스 바이트"로 잰다.
            // (.git·의존성·빌드 산출물·에셋·바이너리·대용량 파일은 어차피 파싱하지 않으므로 제외)
            long size = sourceBytes(analyzeRoot);
            if (size > maxBytes) {
                throw new IllegalArgumentException("저장소가 너무 큼: 소스 " + size / 1024 / 1024 + "MB (상한 " + maxBytes / 1024 / 1024 + "MB)");
            }
            return result;
        } catch (GitAPIException e) {
            deleteQuietly(target);
            throw new IllegalArgumentException("클론 실패: " + e.getMessage(), e);
        } catch (IOException e) {
            deleteQuietly(target);
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            deleteQuietly(target);
            throw e;
        }
    }

    /** 원격 저장소의 HEAD가 가리키는 브랜치 이름 */
    private String defaultBranch(String url) throws GitAPIException {
        Map<String, Ref> refs = Git.lsRemoteRepository().setRemote(url).setTimeout(timeoutSeconds).callAsMap();
        Ref head = refs.get(Constants.HEAD);
        if (head == null) {
            throw new IllegalArgumentException("빈 저장소이거나 기본 브랜치를 알 수 없음: " + url);
        }
        if (head.isSymbolic()) {
            return Repository.shortenRefName(head.getTarget().getName());
        }
        // 서버가 HEAD를 심볼릭 참조로 알려주지 않으면 같은 커밋을 가리키는 브랜치를 고른다
        Collection<Ref> branches = refs.values().stream()
                .filter(r -> r.getName().startsWith(Constants.R_HEADS) && head.getObjectId().equals(r.getObjectId()))
                .toList();
        return branches.stream()
                .map(r -> r.getName().substring(Constants.R_HEADS.length()))
                .filter(n -> n.equals("main") || n.equals("master"))
                .findFirst()
                .or(() -> branches.stream().map(r -> r.getName().substring(Constants.R_HEADS.length())).findFirst())
                .orElseThrow(() -> new IllegalArgumentException("기본 브랜치를 알 수 없음. branch를 지정할 것: " + url));
    }

    static int removeSymbolicLinks(Path root) {
        List<Path> links = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isSymbolicLink).forEach(links::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (Path link : links) {
            try {
                Files.delete(link);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return links.size();
    }

    /** 경로의 어느 단계에라도 들어가면 소스가 아니라고 보는 폴더 (의존성·빌드 산출물·에셋·테스트 등) */
    private static final Set<String> IGNORE_DIRS = Set.of(
            ".git", ".hg", ".svn", ".idea", ".vscode", ".vs", ".gradle", ".mvn",
            "node_modules", "bower_components", "vendor", "packages",
            "dist", "build", "out", "target", "bin", "obj",
            ".venv", "venv", "env", "__pycache__", "Pods", "Carthage", "DerivedData",
            ".next", ".nuxt", "coverage", "storage", "cache", "tmp", "temp",
            "test", "tests", "__tests__", "testdata", "fixtures",
            "assets", "static", "public", "images", "img", "fonts", "media");

    /** 파싱 대상이 아닌 바이너리·에셋·문서 확장자 (소수 문자) */
    private static final Set<String> IGNORE_EXT = Set.of(
            "png", "jpg", "jpeg", "gif", "bmp", "ico", "webp", "tiff", "svg", "psd", "sketch",
            "woff", "woff2", "ttf", "otf", "eot",
            "mp3", "mp4", "wav", "avi", "mov", "webm", "ogg", "flac", "m4a",
            "zip", "tar", "gz", "tgz", "bz2", "xz", "rar", "7z", "jar", "war", "ear",
            "pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx",
            "exe", "dll", "so", "dylib", "class", "o", "a", "lib", "bin", "dat", "wasm",
            "map", "lock", "min");

    /** 파싱하지 않는 파일 이름 (락파일 등) */
    private static final Set<String> IGNORE_NAMES = Set.of(
            "package-lock.json", "yarn.lock", "pnpm-lock.yaml", "composer.lock",
            "gemfile.lock", "cargo.lock", "poetry.lock", "gradle.lockfile");

    /** 파서별 상한(1~2MB)보다 큰 파일은 어차피 안 읽으므로 크기 측정에서도 뺀다 */
    private static final long PER_FILE_MAX = 2_000_000;

    /**
     * root 아래 subPath 하위 폴더 경로를 돌려준다. 저장소 밖을 가리키거나 폴더가 아니면 거절한다.
     * subPath 가 비어 있으면 root 그대로.
     */
    public static Path resolveSubPath(Path root, String subPath) {
        Path base = root.toAbsolutePath().normalize();
        if (subPath == null || subPath.isBlank()) {
            return base;
        }
        Path resolved;
        try {
            resolved = base.resolve(subPath.replace('\\', '/').strip()).normalize();
        } catch (java.nio.file.InvalidPathException e) {
            throw new IllegalArgumentException("잘못된 subPath: " + subPath);
        }
        if (!resolved.startsWith(base)) {
            throw new IllegalArgumentException("subPath 가 저장소 밖을 가리킴: " + subPath);
        }
        if (!Files.isDirectory(resolved)) {
            throw new IllegalArgumentException("subPath 폴더가 없음: " + subPath);
        }
        return resolved;
    }

    /** 엔진이 실제로 파싱할 소스의 바이트 합. 제외 폴더는 아예 내려가지 않는다. */
    static long sourceBytes(Path root) {
        long[] total = {0};
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (!dir.equals(root) && IGNORE_DIRS.contains(dir.getFileName().toString())) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isRegularFile() && attrs.size() <= PER_FILE_MAX && !ignoredFile(file)) {
                        total[0] += attrs.size();
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return total[0];
    }

    private static boolean ignoredFile(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (IGNORE_NAMES.contains(name) || name.endsWith(".min.js") || name.endsWith(".min.css")) {
            return true;
        }
        int dot = name.lastIndexOf('.');
        return dot >= 0 && IGNORE_EXT.contains(name.substring(dot + 1));
    }

    public static void deleteQuietly(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.sorted((a, b) -> b.getNameCount() - a.getNameCount()).forEach(p -> {
                try {
                    // .git/objects 의 파일은 읽기 전용이라 Windows에서 지우려면 쓰기 권한을 먼저 준다
                    p.toFile().setWritable(true);
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.warn("삭제 실패: {}", p);
                }
            });
        } catch (IOException e) {
            log.warn("삭제 실패: {}", root);
        }
    }
}
