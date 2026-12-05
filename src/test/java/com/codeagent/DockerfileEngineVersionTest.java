package com.codeagent;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Docker 이미지는 GitHub Packages 토큰 없이 빌드하려고 cotcha-trail 태그 소스(CORE_CODE_AGENT_REF)를 composite build 로 묶는다.
 * 이 태그가 build.gradle 의 엔진 버전과 다르면 이미지가 옛 엔진으로 빌드된다. 둘이 같은지 본다.
 */
class DockerfileEngineVersionTest {

    @Test
    void Dockerfile_의_엔진_태그가_build_gradle_의_엔진_버전과_같다() throws IOException {
        String gradleVersion = find(Path.of("build.gradle"), "com\\.codeagent:core-code-agent:([0-9][0-9A-Za-z.\\-]*)");
        String dockerTag = find(Path.of("Dockerfile"), "ARG CORE_CODE_AGENT_REF=v([0-9][0-9A-Za-z.\\-]*)");

        assertThat(dockerTag)
                .as("Dockerfile 의 CORE_CODE_AGENT_REF 를 build.gradle 의 core-code-agent 버전(v%s)으로 맞출 것", gradleVersion)
                .isEqualTo(gradleVersion);
    }

    private static String find(Path file, String regex) throws IOException {
        Matcher m = Pattern.compile(regex).matcher(Files.readString(file));
        assertThat(m.find()).as("%s 에서 %s 를 찾지 못함", file, regex).isTrue();
        return m.group(1);
    }
}
