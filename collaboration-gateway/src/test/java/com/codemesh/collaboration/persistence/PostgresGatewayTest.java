package com.codemesh.collaboration.persistence;
import java.time.Instant;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.flywaydb.core.Flyway;
import org.springframework.core.io.ClassPathResource;
import java.nio.charset.StandardCharsets;
import com.codemesh.collaboration.auth.Identity;
import com.codemesh.collaboration.crdt.*;
import com.codemesh.collaboration.service.*;
import com.codemesh.collaboration.websocket.GatewayException;
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT) @Testcontainers
@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
abstract class PostgresGatewayTest {
    @Container static final PostgreSQLContainer<?> DB=new PostgreSQLContainer<>("postgres:17.7")
        .withDatabaseName("codemesh").withUsername("admin").withPassword("test-only-password");
    static final KeyPair KEYS=keys();static final Path PUBLIC_KEY=publicKey();
    static KeyPair keys(){try{var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);return generator.generateKeyPair();}catch(Exception ex){throw new ExceptionInInitializerError(ex);}}
    static Path publicKey(){try{Path file=Files.createTempFile("codemesh-public-",".pem");Files.writeString(file,"-----BEGIN PUBLIC KEY-----\n"+Base64.getMimeEncoder(64,new byte[]{'\n'}).encodeToString(KEYS.getPublic().getEncoded())+"\n-----END PUBLIC KEY-----\n");file.toFile().deleteOnExit();return file;}catch(Exception ex){throw new ExceptionInInitializerError(ex);}}
    @DynamicPropertySource static void settings(DynamicPropertyRegistry p){
        if(!DB.isRunning())DB.start(); // Testcontainers retains lifecycle ownership; ensure DB exists before admin migration.
        var adminSource=new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword());
        Flyway.configure().dataSource(adminSource).locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        var setup=new JdbcTemplate(adminSource);
        try {
            setup.execute(new ClassPathResource("db/setup/grant_gateway_privileges.sql").getContentAsString(StandardCharsets.UTF_8));
            setup.execute(new ClassPathResource("db/004_test_gateway_user.sql").getContentAsString(StandardCharsets.UTF_8));
        } catch(java.io.IOException ex) { throw new IllegalStateException("Test database setup failed",ex); }

        p.add("spring.datasource.url",DB::getJdbcUrl);p.add("spring.datasource.username",()->"gateway_test");p.add("spring.datasource.password",()->"test-only-password");
        p.add("gateway.public-key",()->PUBLIC_KEY.toUri().toString());p.add("gateway.service-token",()->"");p.add("gateway.backfill",()->false);p.add("gateway.issuer",()->"codemesh");p.add("gateway.audience",()->"codemesh-api");
    }
    @Autowired DocumentMutationService service;
    @Autowired DocumentRepository documents;
    @Autowired CrdtEngine engine;
    @Autowired CrdtEncoding encoding;
    @LocalServerPort int port;
    JdbcTemplate admin;UUID workspace,file,other,owner,editor,viewer;
    Identity ownerIdentity,editorIdentity,viewerIdentity;
    @BeforeEach void seed(){
        admin=new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(),DB.getUsername(),DB.getPassword()));
        admin.execute("TRUNCATE users CASCADE");owner=UUID.randomUUID();editor=UUID.randomUUID();viewer=UUID.randomUUID();workspace=UUID.randomUUID();file=UUID.randomUUID();other=UUID.randomUUID();
        for(UUID user:List.of(owner,editor,viewer))admin.update("INSERT INTO users(id,username,email,password_hash) VALUES (?,?,?,'fixture')",user,"u"+user.toString().replace("-",""),user+"@example.test");
        admin.update("INSERT INTO workspaces(id,name,created_by) VALUES (?,'Test',?)",workspace,owner);
        admin.update("INSERT INTO workspace_members(workspace_id,user_id,role) VALUES (?,?,'OWNER'),(?,?,'EDITOR'),(?,?,'VIEWER')",workspace,owner,workspace,editor,workspace,viewer);
        for(UUID f:List.of(file,other))admin.update("INSERT INTO workspace_files(id,workspace_id,name,type) VALUES (?,?,?,'FILE')",f,workspace,f+".txt");
        ownerIdentity=new Identity(owner,Instant.now().plusSeconds(300));editorIdentity=new Identity(editor,Instant.now().plusSeconds(300));viewerIdentity=new Identity(viewer,Instant.now().plusSeconds(300));
        service.initialize(file);service.initialize(other);
    }
    EditBatch insert(UUID actor,UUID replica,long clock,AtomId anchor,String value){return new EditBatch(1,List.of(new InsertOp(new AtomId(actor,replica,clock),anchor,value)));}
}
