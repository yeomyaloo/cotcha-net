package com.codeagent.project;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectTest {

    @Test
    void subPath_가_없으면_분석_루트는_repoPath_전체() {
        Project project = new Project("p", "/work/repo", "java");

        assertThat(project.getSubPath()).isNull();
        assertThat(project.analyzedRoot()).isEqualTo(Path.of("/work/repo").toAbsolutePath().normalize());
    }

    @Test
    void subPath_가_있으면_분석_루트는_그_하위_폴더() {
        Project project = new Project("p", "/work/repo", "java", "app/src");

        assertThat(project.getSubPath()).isEqualTo("app/src");
        assertThat(project.analyzedRoot())
                .isEqualTo(Path.of("/work/repo").resolve("app/src").toAbsolutePath().normalize());
    }

    @Test
    void 빈_subPath_는_null_로_정규화된다() {
        assertThat(new Project("p", "/work/repo", "java", "   ").getSubPath()).isNull();
    }
}
