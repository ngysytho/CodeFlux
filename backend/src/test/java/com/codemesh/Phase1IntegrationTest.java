package com.codemesh;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** Real PostgreSQL, real Spring Security and signed JWTs; no H2 or mocked repositories. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Phase1IntegrationTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.7")
        .withDatabaseName("codemesh").withUsername("codemesh").withPassword("test-only-password");
    static final Path KEY_DIR=keys();
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username",POSTGRES::getUsername);
        registry.add("spring.datasource.password",POSTGRES::getPassword);
        registry.add("codemesh.jwt.private-key",() -> KEY_DIR.resolve("private.pem").toUri().toString());
        registry.add("codemesh.jwt.public-key",() -> KEY_DIR.resolve("public.pem").toUri().toString());
        registry.add("codemesh.auth.requests-per-minute",() -> "10000");
        registry.add("codemesh.jwt.issuer",() -> "codemesh");
        registry.add("codemesh.jwt.audience",() -> "codemesh-api");
    }
    static Path keys() {
        try {
            Path dir=Files.createTempDirectory("codemesh-test-keys-");
            var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);
            var pair=generator.generateKeyPair();
            Files.writeString(dir.resolve("private.pem"),pem("PRIVATE KEY",pair.getPrivate().getEncoded()));
            Files.writeString(dir.resolve("public.pem"),pem("PUBLIC KEY",pair.getPublic().getEncoded()));
            return dir;
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    static String pem(String type,byte[] bytes) {
        return "-----BEGIN "+type+"-----\n"+Base64.getMimeEncoder(64,new byte[]{'\n'}).encodeToString(bytes)+"\n-----END "+type+"-----\n";
    }
    @AfterAll static void removeKeys() throws Exception {
        Files.deleteIfExists(KEY_DIR.resolve("private.pem"));Files.deleteIfExists(KEY_DIR.resolve("public.pem"));Files.deleteIfExists(KEY_DIR);
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtEncoder encoder;
    @Autowired PasswordEncoder passwords;
    record Session(UUID id,String name,String token) {}
    Session owner,editor,viewer,outsider;
    UUID workspace;
    static final String API="/api/v1";
    static final String PASSWORD="example-password";

    @BeforeEach void seed() throws Exception {
        jdbc.execute("TRUNCATE task_files,tasks,workspace_files,workspace_members,workspaces,users CASCADE");
        owner=register("owner");editor=register("editor");viewer=register("viewer");outsider=register("outsider");
        workspace=id(send(201,"POST","/workspaces",owner,Map.of("name","Demo")));
        add(editor,"EDITOR");add(viewer,"VIEWER");
    }
    Session register(String name) throws Exception {
        UUID id=id(send(201,"POST","/auth/register",null,Map.of("username",name,"email",name+"@example.test","password",PASSWORD)));
        String token=send(200,"POST","/auth/login",null,Map.of("email",name+"@example.test","password",PASSWORD)).get("accessToken").asText();
        return new Session(id,name,token);
    }
    void add(Session member,String role) throws Exception {
        send(201,"POST","/workspaces/"+workspace+"/members",owner,Map.of("username",member.name(),"role",role));
    }
    UUID file(String name,String type,UUID parent) throws Exception {
        ObjectNode body=json.createObjectNode().put("name",name).put("type",type);
        if (parent!=null) body.put("parentId",parent.toString());
        return id(send(201,"POST","/workspaces/"+workspace+"/files",editor,body));
    }
    UUID task(UUID file,UUID assignee) throws Exception {
        ObjectNode body=json.createObjectNode().put("title","Implement discount");
        if (assignee!=null) body.put("assignedTo",assignee.toString());
        if (file!=null) body.putArray("fileIds").add(file.toString());
        return id(send(201,"POST","/workspaces/"+workspace+"/tasks",editor,body));
    }
    UUID id(JsonNode node) { return UUID.fromString(node.get("id").asText()); }
    MvcResult call(String method,String path,Session user,Object body) throws Exception {
        var req=MockMvcRequestBuilders.request(HttpMethod.valueOf(method),API+path);
        if (user!=null) req.header(HttpHeaders.AUTHORIZATION,"Bearer "+user.token());
        if (body!=null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        return mvc.perform(req).andReturn();
    }
    JsonNode send(int expected,String method,String path,Session user,Object body) throws Exception {
        var result=call(method,path,user,body);
        assertEquals(expected,result.getResponse().getStatus(),method+" "+path);
        String response=result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return response.isBlank() ? json.getNodeFactory().nullNode() : json.readTree(response);
    }
    String token(String issuer,List<String> audience,Instant issued,Instant expires) {
        var claims=JwtClaimsSet.builder().issuer(issuer).subject(owner.id().toString()).audience(audience)
            .issuedAt(issued).expiresAt(expires).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),claims)).getTokenValue();
    }

    @Test void authenticationNormalizesAndNeverExposesHashes() throws Exception {
        JsonNode profile=send(201,"POST","/auth/register",null,Map.of("username"," MiXeD ","email"," MIXED@example.test ","password",PASSWORD));
        assertEquals("mixed",profile.get("username").asText());assertEquals("mixed@example.test",profile.get("email").asText());
        assertFalse(profile.has("passwordHash"));assertFalse(profile.has("password_hash"));
        send(409,"POST","/auth/register",null,Map.of("username","mixed","email","another@example.test","password",PASSWORD));
        send(409,"POST","/auth/register",null,Map.of("username","another","email","mixed@EXAMPLE.test","password",PASSWORD));
        JsonNode login=send(200,"POST","/auth/login",null,Map.of("email","MIXED@EXAMPLE.TEST","password",PASSWORD));
        assertEquals(1800,login.get("expiresIn").asInt());assertEquals("Bearer",login.get("tokenType").asText());
        String hash=jdbc.queryForObject("select password_hash from users where username='mixed'",String.class);
        assertNotEquals(PASSWORD,hash);assertTrue(passwords.matches(PASSWORD,hash));
        send(401,"POST","/auth/login",null,Map.of("email","mixed@example.test","password","wrong-password"));
        send(401,"POST","/auth/login",null,Map.of("email","missing@example.test","password",PASSWORD));
        JsonNode me=send(200,"GET","/me",owner,null);assertEquals(owner.id().toString(),me.get("id").asText());assertFalse(me.has("passwordHash"));
    }
    @Test void passwordLengthUsesUtf8BytesAndRejectsOversize() throws Exception {
        for (String password:List.of("short","a".repeat(73),"é".repeat(37)))
            send(400,"POST","/auth/register",null,Map.of("username","invalid","email","invalid@example.test","password",password));
        send(201,"POST","/auth/register",null,Map.of("username","boundary","email","boundary@example.test","password","é".repeat(36)));
    }
    @Test void jwtSignatureIssuerAudienceAndExpiryAreEnforced() throws Exception {
        send(401,"GET","/me",null,null);
        send(401,"GET","/me",new Session(owner.id(),"bad","invalid.jwt.token"),null);
        Instant now=Instant.now();
        for (String token:List.of(token("codemesh",List.of("codemesh-api"),now.minusSeconds(200),now.minusSeconds(60)),
                token("wrong",List.of("codemesh-api"),now,now.plusSeconds(100)),
                token("codemesh",List.of("wrong"),now,now.plusSeconds(100))))
            send(401,"GET","/me",new Session(owner.id(),"bad",token),null);
        String[] parts=owner.token().split("\\.");
        String signature=parts[2];
        String corrupt=parts[0]+"."+parts[1]+"."+(signature.charAt(0)=='A' ? "B" : "A")+signature.substring(1);
        send(401,"GET","/me",new Session(owner.id(),"bad",corrupt),null);
    }
    @Test void workspaceLifecycleAndOwnerProtection() throws Exception {
        assertEquals(1,jdbc.queryForObject("select count(*) from workspace_members where workspace_id=? and role='OWNER'",Integer.class,workspace));
        JsonNode list=send(200,"GET","/workspaces",owner,null);assertEquals(1,list.get("totalElements").asInt());
        send(200,"GET","/workspaces/"+workspace,viewer,null);
        send(403,"PATCH","/workspaces/"+workspace,editor,Map.of("name","Forbidden"));
        send(403,"DELETE","/workspaces/"+workspace,viewer,null);
        send(409,"DELETE","/workspaces/"+workspace+"/members/"+owner.id(),owner,null);
        send(409,"PATCH","/workspaces/"+workspace+"/members/"+owner.id(),owner,Map.of("role","EDITOR"));
        send(409,"PATCH","/workspaces/"+workspace+"/members/"+editor.id(),owner,Map.of("role","OWNER"));
        send(409,"POST","/workspaces/"+workspace+"/members",owner,Map.of("username",outsider.name(),"role","OWNER"));
        send(200,"PATCH","/workspaces/"+workspace,owner,Map.of("name","Renamed","description","Description"));
        send(204,"DELETE","/workspaces/"+workspace,owner,null);
        assertEquals("ARCHIVED",send(200,"GET","/workspaces/"+workspace,viewer,null).get("status").asText());
        send(409,"POST","/workspaces/"+workspace+"/files",editor,Map.of("name","x.py","type","FILE"));
        send(409,"POST","/workspaces/"+workspace+"/tasks",owner,Map.of("title","No writes"));
        send(409,"POST","/workspaces/"+workspace+"/members",owner,Map.of("username",outsider.name(),"role","EDITOR"));
    }
    @Test void membershipCrudAndRevocationClearAssignments() throws Exception {
        send(403,"POST","/workspaces/"+workspace+"/members",editor,Map.of("username",outsider.name(),"role","EDITOR"));
        send(200,"PATCH","/workspaces/"+workspace+"/members/"+viewer.id(),owner,Map.of("role","EDITOR"));
        assertEquals(3,send(200,"GET","/workspaces/"+workspace+"/members",viewer,null).get("totalElements").asInt());
        UUID f=file("assigned.py","FILE",null),t=task(f,editor.id());
        send(200,"PATCH","/files/"+f,owner,Map.of("assignedTo",editor.id()));
        send(204,"DELETE","/workspaces/"+workspace+"/members/"+editor.id(),owner,null);
        assertNull(jdbc.queryForObject("select assigned_to from tasks where id=?",UUID.class,t));
        assertNull(jdbc.queryForObject("select assigned_to from workspace_files where id=?",UUID.class,f));
        send(404,"GET","/files/"+f,editor,null);send(404,"PATCH","/tasks/"+t,editor,Map.of("title","No permission"));
        send(404,"POST","/workspaces/"+workspace+"/files",editor,Map.of("name","denied.py","type","FILE"));
    }
    @Test void viewerCanReadButCannotMutateAndOutsiderGetsNotFound() throws Exception {
        UUID f=file("read.py","FILE",null),t=task(f,null);
        for (String path:List.of("/workspaces/"+workspace,"/workspaces/"+workspace+"/files","/workspaces/"+workspace+"/tasks",
                "/workspaces/"+workspace+"/members","/files/"+f,"/tasks/"+t)) {
            send(200,"GET",path,viewer,null);send(404,"GET",path,outsider,null);
        }
        send(403,"POST","/workspaces/"+workspace+"/files",viewer,Map.of("name","no.py","type","FILE"));
        send(403,"PATCH","/files/"+f,viewer,Map.of("name","no.py"));
        send(403,"DELETE","/files/"+f,viewer,null);
        send(403,"POST","/workspaces/"+workspace+"/tasks",viewer,Map.of("title","No"));
        send(403,"PATCH","/tasks/"+t,viewer,Map.of("status","DONE"));
        send(403,"DELETE","/tasks/"+t,viewer,null);
    }
    @Test void crossWorkspaceParentsAssignmentsAndTaskFilesAreRejectedAtomically() throws Exception {
        UUID foreignWorkspace=id(send(201,"POST","/workspaces",outsider,Map.of("name","Other")));
        UUID foreignFolder=id(send(201,"POST","/workspaces/"+foreignWorkspace+"/files",outsider,Map.of("name","src","type","FOLDER")));
        UUID foreignFile=id(send(201,"POST","/workspaces/"+foreignWorkspace+"/files",outsider,Map.of("name","other.py","type","FILE")));
        UUID local=file("local.py","FILE",null),t=task(local,null);
        send(400,"POST","/workspaces/"+workspace+"/files",editor,Map.of("name","x.py","type","FILE","parentId",foreignFolder));
        send(400,"PATCH","/files/"+local,editor,Map.of("parentId",foreignFolder));
        send(400,"PATCH","/files/"+local,editor,Map.of("assignedTo",outsider.id()));
        send(400,"POST","/workspaces/"+workspace+"/tasks",editor,Map.of("title","Invalid","assignedTo",outsider.id()));
        send(400,"PATCH","/tasks/"+t,editor,Map.of("title","Must roll back","fileIds",List.of(local,foreignFile)));
        JsonNode after=send(200,"GET","/tasks/"+t,owner,null);
        assertEquals("Implement discount",after.get("title").asText());assertEquals(1,after.get("fileIds").size());
        send(400,"POST","/workspaces/"+workspace+"/tasks",editor,Map.of("title","Invalid","fileIds",List.of(foreignFile)));
    }
    @Test void fileLifecycleTreeRulesAndPatchNulls() throws Exception {
        UUID a=file("src","FOLDER",null),b=file("nested","FOLDER",a),f=file("main.py","FILE",b);
        send(409,"PATCH","/files/"+a,editor,Map.of("parentId",b));
        send(409,"DELETE","/files/"+a,editor,null);
        send(400,"PATCH","/files/"+a,editor,Map.of("parentId",f));
        for (String name:List.of("../x","a/b","a\\b",".","..","   "))
            send(400,"POST","/workspaces/"+workspace+"/files",editor,Map.of("name",name,"type","FILE"));
        send(400,"POST","/workspaces/"+workspace+"/files",editor,Map.of("name","folder","type","FOLDER","language","python"));
        send(200,"PATCH","/files/"+f,editor,Map.of("assignedTo",editor.id(),"language","python"));
        ObjectNode clear=json.createObjectNode().put("name","app.py");clear.putNull("parentId");clear.putNull("assignedTo");clear.putNull("language");
        JsonNode changed=send(200,"PATCH","/files/"+f,editor,clear);
        assertTrue(changed.get("parentId").isNull());assertTrue(changed.get("assignedTo").isNull());assertTrue(changed.get("language").isNull());
        assertEquals(2,send(200,"GET","/workspaces/"+workspace+"/files?parentId=root",viewer,null).get("totalElements").asInt());
        send(204,"DELETE","/files/"+b,editor,null);send(204,"DELETE","/files/"+a,editor,null);
        UUID t=task(f,null);send(204,"DELETE","/files/"+f,editor,null);
        send(404,"GET","/files/"+f,owner,null);
        assertNotNull(jdbc.queryForObject("select deleted_at from workspace_files where id=?",java.sql.Timestamp.class,f));
        assertEquals(0,send(200,"GET","/tasks/"+t,owner,null).get("fileIds").size());
        file("app.py","FILE",null); // Soft deletion frees the active sibling name.
    }
    @Test void taskLifecycleFiltersAndNullAssignments() throws Exception {
        UUID f=file("task.py","FILE",null),t=task(f,editor.id());
        ObjectNode patch=json.createObjectNode().put("title","Done").put("status","DONE");
        patch.putNull("assignedTo");patch.putNull("description");patch.putArray("fileIds");
        JsonNode updated=send(200,"PATCH","/tasks/"+t,editor,patch);
        assertEquals("Done",updated.get("title").asText());assertTrue(updated.get("assignedTo").isNull());assertTrue(updated.get("fileIds").isEmpty());
        assertEquals(1,send(200,"GET","/workspaces/"+workspace+"/tasks?status=DONE",viewer,null).get("totalElements").asInt());
        send(400,"PATCH","/tasks/"+t,editor,Map.of("status","INVALID"));
        send(204,"DELETE","/tasks/"+t,editor,null);send(404,"GET","/tasks/"+t,owner,null);
        assertEquals(0,jdbc.queryForObject("select count(*) from task_files where task_id=?",Integer.class,t));
    }
    @Test void paginationAndUnknownFieldsAreValidated() throws Exception {
        send(400,"GET","/workspaces?size=101",owner,null);send(400,"GET","/workspaces?page=-1",owner,null);
        send(400,"POST","/workspaces/"+workspace+"/files",owner,Map.of("name","x.py","type","FILE","content","deferred"));
        send(400,"POST","/workspaces/"+workspace+"/tasks",owner,Map.of("title","   "));
    }
    @Test void databaseConstraintsRejectBypassOfServiceChecks() throws Exception {
        UUID f=file("unique.py","FILE",null),t=task(f,null);
        UUID other=id(send(201,"POST","/workspaces",outsider,Map.of("name","Other")));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update(
            "insert into workspace_files(id,workspace_id,name,type) values (?,?,?,?)",UUID.randomUUID(),workspace,"unique.py","FILE"));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update(
            "insert into workspace_members(workspace_id,user_id,role) values (?,?,'OWNER')",workspace,outsider.id()));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update tasks set assigned_to=? where id=?",outsider.id(),t));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update tasks set status='INVALID' where id=?",t));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update task_files set workspace_id=? where task_id=?",other,t));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update users set username='UPPERCASE' where id=?",owner.id()));
        UUID foreignFolder=id(send(201,"POST","/workspaces/"+other+"/files",outsider,Map.of("name","folder","type","FOLDER")));
        assertThrows(DataIntegrityViolationException.class,() -> jdbc.update("update workspace_files set parent_id=? where id=?",foreignFolder,f));
    }
    @Test void duplicateRootAndChildNamesCannotRace() throws Exception {
        assertEquals(List.of(201,409),race(
            () -> call("POST","/workspaces/"+workspace+"/files",editor,Map.of("name","race.py","type","FILE")).getResponse().getStatus(),
            () -> call("POST","/workspaces/"+workspace+"/files",owner,Map.of("name","race.py","type","FILE")).getResponse().getStatus()));
        UUID folder=file("folder","FOLDER",null);
        assertEquals(List.of(201,409),race(
            () -> call("POST","/workspaces/"+workspace+"/files",editor,Map.of("name","child.py","type","FILE","parentId",folder)).getResponse().getStatus(),
            () -> call("POST","/workspaces/"+workspace+"/files",owner,Map.of("name","child.py","type","FILE","parentId",folder)).getResponse().getStatus()));
    }
    @Test void concurrentFolderMovesCannotCreateCycle() throws Exception {
        UUID a=file("a","FOLDER",null),b=file("b","FOLDER",null);
        assertEquals(List.of(200,409),race(
            () -> call("PATCH","/files/"+a,editor,Map.of("parentId",b)).getResponse().getStatus(),
            () -> call("PATCH","/files/"+b,owner,Map.of("parentId",a)).getResponse().getStatus()));
        UUID pa=jdbc.queryForObject("select parent_id from workspace_files where id=?",UUID.class,a);
        UUID pb=jdbc.queryForObject("select parent_id from workspace_files where id=?",UUID.class,b);
        assertFalse(b.equals(pa) && a.equals(pb));
    }
    @Test void memberRemovalAndConcurrentAssignmentRemainConsistent() throws Exception {
        UUID f=file("race-assignment.py","FILE",null);
        List<Integer> statuses=race(
            () -> call("DELETE","/workspaces/"+workspace+"/members/"+editor.id(),owner,null).getResponse().getStatus(),
            () -> call("PATCH","/files/"+f,owner,Map.of("assignedTo",editor.id())).getResponse().getStatus());
        assertTrue(statuses.equals(List.of(200,204)) || statuses.equals(List.of(204,400)));
        assertNull(jdbc.queryForObject("select assigned_to from workspace_files where id=?",UUID.class,f));
        assertEquals(0,jdbc.queryForObject("select count(*) from workspace_members where workspace_id=? and user_id=?",Integer.class,workspace,editor.id()));
    }
    @Test void workspaceCreationRollsBackIfOwnerMembershipFails() throws Exception {
        // Inject failure at the database boundary after workspace insertion, proving both writes roll back.
        jdbc.execute("CREATE FUNCTION reject_test_owner() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.role='OWNER' THEN RAISE EXCEPTION 'test owner insert failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reject_test_owner BEFORE INSERT ON workspace_members FOR EACH ROW EXECUTE FUNCTION reject_test_owner()");
        try {
            try { call("POST","/workspaces",owner,Map.of("name","Must roll back")); } catch (jakarta.servlet.ServletException ignored) { }
            assertEquals(0,jdbc.queryForObject("select count(*) from workspaces where name='Must roll back'",Integer.class));
        } finally {
            jdbc.execute("DROP TRIGGER reject_test_owner ON workspace_members");jdbc.execute("DROP FUNCTION reject_test_owner()");
        }
    }
    @Test void failedMemberRemovalRollsBackAssignmentCleanup() throws Exception {
        UUID f=file("keep-assignment.py","FILE",null),t=task(f,editor.id());
        send(200,"PATCH","/files/"+f,owner,Map.of("assignedTo",editor.id()));
        jdbc.execute("CREATE FUNCTION reject_test_removal() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'test removal failure'; END $$");
        jdbc.execute("CREATE TRIGGER reject_test_removal BEFORE DELETE ON workspace_members FOR EACH ROW EXECUTE FUNCTION reject_test_removal()");
        try {
            send(500,"DELETE","/workspaces/"+workspace+"/members/"+editor.id(),owner,null);
            assertEquals(editor.id(),jdbc.queryForObject("select assigned_to from workspace_files where id=?",UUID.class,f));
            assertEquals(editor.id(),jdbc.queryForObject("select assigned_to from tasks where id=?",UUID.class,t));
            assertEquals(1,jdbc.queryForObject("select count(*) from workspace_members where workspace_id=? and user_id=?",Integer.class,workspace,editor.id()));
        } finally {
            jdbc.execute("DROP TRIGGER reject_test_removal ON workspace_members");jdbc.execute("DROP FUNCTION reject_test_removal()");
        }
    }
    @Test void applicationRestartValidatesSchemaAndPreservesData() {
        Map<String,Object> properties=new HashMap<>();
        properties.put("spring.datasource.url",POSTGRES.getJdbcUrl());properties.put("spring.datasource.username",POSTGRES.getUsername());
        properties.put("spring.datasource.password",POSTGRES.getPassword());properties.put("spring.jpa.hibernate.ddl-auto","validate");
        properties.put("spring.sql.init.mode","never");properties.put("server.port","0");
        properties.put("codemesh.jwt.private-key",KEY_DIR.resolve("private.pem").toUri().toString());
        properties.put("codemesh.jwt.public-key",KEY_DIR.resolve("public.pem").toUri().toString());
        for (int restart=0;restart<2;restart++) {
            // Command-line values override application.yml and do not rely on ambient DB credentials.
            String[] args=properties.entrySet().stream().map(e -> "--"+e.getKey()+"="+e.getValue()).toArray(String[]::new);
            try (var context=new SpringApplicationBuilder(CodeMeshApplication.class).web(WebApplicationType.SERVLET).run(args)) {
                assertEquals("Demo",context.getBean(JdbcTemplate.class).queryForObject("select name from workspaces where id=?",String.class,workspace));
            }
        }
    }
    @Test void openApiAndHealthAreAvailable() throws Exception {
        var response=mvc.perform(MockMvcRequestBuilders.get("/v3/api-docs")).andReturn();
        assertEquals(200,response.getResponse().getStatus());
        JsonNode document=json.readTree(response.getResponse().getContentAsString());
        assertTrue(document.path("paths").has("/api/v1/files/{fid}"));
        assertTrue(document.path("components").path("securitySchemes").has("bearerAuth"));
        assertEquals(200,mvc.perform(MockMvcRequestBuilders.get("/actuator/health")).andReturn().getResponse().getStatus());
    }
    List<Integer> race(Callable<Integer> first,Callable<Integer> second) throws Exception {
        CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);
        try (var executor=Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> futures=new ArrayList<>();
            for (Callable<Integer> action:List.of(first,second)) futures.add(executor.submit(() -> {
                ready.countDown();if (!start.await(5,TimeUnit.SECONDS)) throw new IllegalStateException("Race start timed out");return action.call();
            }));
            assertTrue(ready.await(5,TimeUnit.SECONDS));start.countDown();
            List<Integer> statuses=new ArrayList<>();for (var future:futures) statuses.add(future.get(20,TimeUnit.SECONDS));
            return statuses.stream().sorted().toList();
        } finally { start.countDown(); }
    }
}
