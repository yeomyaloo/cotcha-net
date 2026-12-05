package com.codeagent.codegraph.ingest;

import com.codeagent.agent.tool.ListEntryPointsTool;
import com.codeagent.agent.tool.ListSinkPathsTool;
import com.codeagent.agent.tool.ToolContext;
import com.codeagent.agent.tool.ToolInput;
import com.codeagent.codegraph.ingest.CodeGraphIndexer.IndexResult;
import com.codeagent.codegraph.query.CodeGraphQuery;
import com.codeagent.codegraph.query.CodeGraphQuery.EntryPointView;
import com.codeagent.project.Project;
import com.codeagent.project.ProjectRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 함수 안에서 블루프린트를 만들어 돌려주는 Flask 앱(construct_blueprint 팩터리, 인자로 넘긴 블루프린트)이
 * DB 저장 → 조회 → 에이전트 도구까지 진입점·인증 단서·위험 지점 경로로 나오는지 확인한다.
 * 로컬 PostgreSQL 이 필요하다. API 키는 필요 없다.
 */
@SpringBootTest
class FlaskCodeGraphTest {

    private static final Path FIXTURE = Path.of("src/test/resources/fixtures/flask-factory-app").toAbsolutePath();

    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private CodeGraphIndexer indexer;
    @Autowired
    private CodeGraphQuery query;
    @Autowired
    private ListEntryPointsTool listEntryPoints;
    @Autowired
    private ListSinkPathsTool listSinkPaths;

    private Project project;
    private IndexResult result;

    @BeforeEach
    void setUp() {
        project = projectRepository.save(new Project("flask-factory-app", FIXTURE.toString(), "java"));
        result = indexer.index(project.getId());
    }

    @Test
    void 팩터리_블루프린트의_라우트를_등록한_경로로_저장한다() {
        assertThat(result.languages()).containsExactly("python");
        assertThat(query.entryPoints(project.getId())).extracting(e -> e.httpMethod() + " " + e.path())
                .containsExactlyInAnyOrder("POST /tags/export/<uuid>", "GET /rss/watch/<uuid>");

        EntryPointView export = query.entryPoints(project.getId()).stream()
                .filter(e -> e.path().equals("/tags/export/<uuid>")).findFirst().orElseThrow();
        assertThat(export.framework()).isEqualTo("flask");
        assertThat(export.guards()).containsExactly("login_optionally_required", "before_request:check_authentication");
    }

    @Test
    void 에이전트_도구가_팩터리_블루프린트_진입점과_위험_지점_경로를_보여준다() {
        ToolContext context = new ToolContext(project.getId(), FIXTURE, null, null, "test");

        String entries = listEntryPoints.execute(new ToolInput(Map.of()), context);
        assertThat(entries).contains("POST /tags/export/<uuid>", "GET /rss/watch/<uuid>",
                "인증 단서: login_optionally_required, before_request:check_authentication");

        String paths = listSinkPaths.execute(new ToolInput(Map.of()), context);
        assertThat(paths).contains("[COMMAND CWE-78] subprocess.run", "construct_blueprint.export");
    }
}
