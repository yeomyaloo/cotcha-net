package com.codeagent.project.source;

import com.codeagent.project.source.GitCloner.CloneResult;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 네트워크 없이 로컬 원격 저장소를 만들어서 클론을 확인한다.
 */
class GitClonerTest {

    @TempDir
    Path temp;

    private Path remote;
    private String remoteUrl;
    private RevCommit secondCommit;

    @BeforeEach
    void setUp() throws Exception {
        remote = temp.resolve("remote");
        try (Git git = Git.init().setDirectory(remote.toFile()).setInitialBranch("main").call()) {
            Files.writeString(remote.resolve("App.java"), "class App {}");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("첫 커밋").setSign(false).call();
            Files.writeString(remote.resolve("App.java"), "class App { void run() {} }");
            git.add().addFilepattern(".").call();
            secondCommit = git.commit().setMessage("두 번째 커밋").setSign(false).call();

            git.branchCreate().setName("feature").call();
            git.checkout().setName("feature").call();
            Files.writeString(remote.resolve("Feature.java"), "class Feature {}");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("기능 브랜치").setSign(false).call();
            git.checkout().setName("main").call();
        }
        remoteUrl = remote.toUri().toString();
    }

    @Test
    void 기본_브랜치의_최신_커밋_하나만_받는다() throws Exception {
        Path target = temp.resolve("clone");
        CloneResult result = new GitCloner(30, Long.MAX_VALUE).cloneInto(remoteUrl, null, target);

        assertThat(result.branch()).isEqualTo("main");
        assertThat(result.commitSha()).isEqualTo(secondCommit.name());
        assertThat(Files.readString(target.resolve("App.java"))).contains("run()");
        assertThat(target.resolve("Feature.java")).doesNotExist();
        try (Git git = Git.open(target.toFile())) {
            assertThat(git.log().call()).as("얕은 클론").hasSize(1);
        }
    }

    @Test
    void 지정한_브랜치를_받는다() {
        Path target = temp.resolve("clone");
        CloneResult result = new GitCloner(30, Long.MAX_VALUE).cloneInto(remoteUrl, "feature", target);

        assertThat(result.branch()).isEqualTo("feature");
        assertThat(target.resolve("Feature.java")).exists();
    }

    @Test
    void 없는_브랜치면_실패하고_폴더를_지운다() {
        Path target = temp.resolve("clone");

        assertThatThrownBy(() -> new GitCloner(30, Long.MAX_VALUE).cloneInto(remoteUrl, "nope", target))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(target).doesNotExist();
    }

    @Test
    void 크기_상한을_넘으면_실패하고_폴더를_지운다() {
        Path target = temp.resolve("clone");

        assertThatThrownBy(() -> new GitCloner(30, 10).cloneInto(remoteUrl, null, target))
                .hasMessageContaining("너무 큼");
        assertThat(target).doesNotExist();
    }

    private static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    void 소스_바이트는_의존성_에셋_대용량_파일을_뺀다() throws IOException {
        Path repo = Files.createDirectories(temp.resolve("sized"));
        // 소스 100바이트
        write(repo.resolve("src/App.java"), "x".repeat(100));
        // 제외 대상들
        write(repo.resolve("vendor/lib.php"), "y".repeat(10_000));
        write(repo.resolve("node_modules/dep.js"), "z".repeat(10_000));
        write(repo.resolve(".git/objects/blob"), "g".repeat(10_000));
        write(repo.resolve("public/logo.png"), "p".repeat(10_000)); // 폴더+확장자 둘 다 제외
        write(repo.resolve("assets/app.min.js"), "m".repeat(10_000));
        write(repo.resolve("yarn.lock"), "l".repeat(10_000));
        Files.write(repo.resolve("big.java"), new byte[3_000_000]); // per-file 상한 초과

        assertThat(GitCloner.sourceBytes(repo)).isEqualTo(100);
    }

    @Test
    void 소스가_상한을_넘지_않으면_대용량_의존성이_있어도_통과한다() throws Exception {
        Path bulky = Files.createDirectories(temp.resolve("bulky"));
        try (Git git = Git.init().setDirectory(bulky.toFile()).setInitialBranch("main").call()) {
            Files.writeString(bulky.resolve("App.java"), "class App {}"); // 작은 소스
            Files.createDirectories(bulky.resolve("vendor"));
            Files.write(bulky.resolve("vendor/blob.bin"), new byte[2_000_000]); // 큰 의존성(제외 대상)
            git.add().addFilepattern(".").call();
            git.commit().setMessage("vendor 포함").setSign(false).call();
        }
        Path target = temp.resolve("bulky-clone");
        // 상한 1MB: 디스크 전체(약 2MB)로 쟀으면 실패했을 것
        CloneResult result = new GitCloner(30, 1024 * 1024).cloneInto(bulky.toUri().toString(), null, target);

        assertThat(result.branch()).isEqualTo("main");
        assertThat(target.resolve("App.java")).exists();
    }

    @Test
    void subPath_가_있으면_그_하위트리의_소스로_상한을_잰다() throws Exception {
        Path repo = Files.createDirectories(temp.resolve("mono"));
        try (Git git = Git.init().setDirectory(repo.toFile()).setInitialBranch("main").call()) {
            write(repo.resolve("app/App.java"), "class App {}");           // 분석 대상(작음)
            Files.createDirectories(repo.resolve("legacy"));
            Files.write(repo.resolve("legacy/blob.bin"), new byte[2_000_000]); // 분석 밖 대용량
            git.add().addFilepattern(".").call();
            git.commit().setMessage("mono").setSign(false).call();
        }
        Path target = temp.resolve("mono-clone");
        // 상한 1MB. subPath=app 만 재면 통과
        CloneResult result = new GitCloner(30, 1024 * 1024).cloneInto(repo.toUri().toString(), null, target, "app");
        assertThat(result.branch()).isEqualTo("main");
        assertThat(target.resolve("app/App.java")).exists();
    }

    @Test
    void 없는_subPath_면_실패하고_폴더를_지운다() {
        Path target = temp.resolve("clone");
        assertThatThrownBy(() -> new GitCloner(30, Long.MAX_VALUE).cloneInto(remoteUrl, null, target, "nope"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("subPath");
        assertThat(target).doesNotExist();
    }

    @Test
    void resolveSubPath_는_저장소_밖을_막는다() throws IOException {
        Path root = Files.createDirectories(temp.resolve("root"));
        Files.createDirectories(root.resolve("app"));

        assertThat(GitCloner.resolveSubPath(root, "app")).isEqualTo(root.resolve("app").toAbsolutePath().normalize());
        assertThat(GitCloner.resolveSubPath(root, null)).isEqualTo(root.toAbsolutePath().normalize());
        assertThatThrownBy(() -> GitCloner.resolveSubPath(root, "../secret")).hasMessageContaining("밖");
        assertThatThrownBy(() -> GitCloner.resolveSubPath(root, "missing")).hasMessageContaining("없음");
    }

    @Test
    void 심볼릭_링크를_지운다() throws IOException {
        Path dir = Files.createDirectories(temp.resolve("repo"));
        Path link = dir.resolve("secret");
        try {
            Files.createSymbolicLink(link, temp.resolve("remote/App.java"));
        } catch (IOException | UnsupportedOperationException e) {
            assumeTrue(false, "이 환경은 심볼릭 링크를 만들 수 없음");
        }

        assertThat(GitCloner.removeSymbolicLinks(dir)).isEqualTo(1);
        assertThat(link).doesNotExist();
    }
}
