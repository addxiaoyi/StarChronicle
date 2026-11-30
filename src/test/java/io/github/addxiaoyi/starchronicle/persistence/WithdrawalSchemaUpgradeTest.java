package io.github.addxiaoyi.starchronicle.persistence;

import io.github.addxiaoyi.starchronicle.api.PlayerContext;
import io.github.addxiaoyi.starchronicle.config.StoryDefinition;
import io.github.addxiaoyi.starchronicle.core.StoryInstance;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.*;
import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Uses literal pre-withdrawal DDL to exercise the production v11-to-v12 upgrade. */
class WithdrawalSchemaUpgradeTest {
    @TempDir Path directory;
    private static final UUID PLAYER=UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final String INSTANCE="v11:instance",EVENT="v11:event";
    private static final Instant TIME=Instant.parse("2026-11-25T09:00:00Z");

    private static final String V11_CHOICE_DDL="CREATE TABLE story_choice_log("+
            "seq INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT NOT NULL UNIQUE,"+
            "instance_id TEXT NOT NULL REFERENCES instances(id),source_event_id TEXT NOT NULL REFERENCES events(id),"+
            "story_id TEXT NOT NULL,story_version TEXT NOT NULL,node_id TEXT NOT NULL,"+
            "kind TEXT NOT NULL CHECK(kind IN ('BALLOT','RESOLUTION')),actor_key TEXT NOT NULL,"+
            "player_id TEXT,nation_id TEXT NOT NULL,scope_key TEXT NOT NULL,revision INTEGER NOT NULL CHECK(revision>0),"+
            "choice_id TEXT NOT NULL,chosen_at TEXT,committed_by TEXT,"+
            "provenance TEXT NOT NULL CHECK(provenance IN ('LIVE','LEGACY_INSTANCE')),"+
            "CHECK((kind='BALLOT' AND player_id IS NOT NULL) OR (kind='RESOLUTION' AND player_id IS NULL)),"+
            "CHECK((provenance='LIVE' AND chosen_at IS NOT NULL AND committed_by IS NOT NULL) OR (provenance='LEGACY_INSTANCE' AND chosen_at IS NULL AND committed_by IS NULL)),"+
            "UNIQUE(instance_id,node_id,kind,actor_key,revision))";

    private Path database(){return directory.resolve("withdrawal-v11.db");}
    private Connection open()throws Exception{
        Class.forName("org.sqlite.JDBC");Connection c=DriverManager.getConnection("jdbc:sqlite:"+database().toAbsolutePath());
        try(var s=c.createStatement()){s.execute("PRAGMA foreign_keys=ON");}return c;
    }
    private static StoryDefinition definition(){
        var choices=Map.of("yes",new StoryDefinition.Choice("Yes","end",null,null,List.of()));
        return new StoryDefinition("v11-story","1","v11",StoryDefinition.Scope.WORLD,List.of("TEST"),null,"vote",0,
                Map.of("vote",new StoryDefinition.Node("Vote",null,null,1,choices,List.of(),false),"end",new StoryDefinition.Node("End",null,null,1,Map.of(),List.of(),true)));
    }
    private static String json(Object value){return SqliteStore.json(value);}

    private void createLiteralV11(boolean missingParent)throws Exception{
        try(var c=open();var s=c.createStatement()){
            if(missingParent)s.execute("PRAGMA foreign_keys=OFF");
            c.setAutoCommit(false);
            s.execute("CREATE TABLE events(id TEXT PRIMARY KEY,type TEXT NOT NULL,time TEXT NOT NULL,hash TEXT NOT NULL,json TEXT NOT NULL)");
            s.execute("CREATE TABLE instances(id TEXT PRIMARY KEY,story TEXT NOT NULL,scope TEXT NOT NULL,completed INTEGER NOT NULL,updated TEXT NOT NULL,json TEXT NOT NULL)");
            s.execute(V11_CHOICE_DDL);
            s.execute("CREATE INDEX story_choice_player ON story_choice_log(player_id,story_id,story_version,node_id,kind,seq DESC)");
            s.execute("CREATE INDEX story_choice_scope ON story_choice_log(scope_key,story_id,story_version,node_id,kind,seq DESC)");
            var definition=definition();var instance=new StoryInstance(INSTANCE,definition,"world",EVENT,"vote",Map.of(PLAYER,"north"),Map.of(PLAYER,"yes"),Map.of(),TIME,TIME,false);
            try(var event=c.prepareStatement("INSERT INTO events VALUES(?,?,?,?,?)")){
                event.setString(1,EVENT);event.setString(2,"TEST");event.setString(3,TIME.toString());event.setString(4,"fixture");event.setString(5,"{}");event.executeUpdate();
            }
            try(var insert=c.prepareStatement("INSERT INTO instances VALUES(?,?,?,?,?,?)")){
                insert.setString(1,INSTANCE);insert.setString(2,definition.id());insert.setString(3,"world");insert.setInt(4,0);insert.setString(5,TIME.toString());insert.setString(6,json(instance));insert.executeUpdate();
            }
            try(var insert=c.prepareStatement("INSERT INTO story_choice_log(id,instance_id,source_event_id,story_id,story_version,node_id,kind,actor_key,player_id,nation_id,scope_key,revision,choice_id,chosen_at,committed_by,provenance) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")){
                insert.setString(1,"v11:ballot");insert.setString(2,missingParent?"missing-instance":INSTANCE);insert.setString(3,EVENT);
                insert.setString(4,definition.id());insert.setString(5,definition.version());insert.setString(6,"vote");insert.setString(7,"BALLOT");
                insert.setString(8,"player:"+PLAYER);insert.setString(9,PLAYER.toString());insert.setString(10,"north");insert.setString(11,"world");insert.setLong(12,1);
                insert.setString(13,"yes");insert.setNull(14,Types.VARCHAR);insert.setNull(15,Types.VARCHAR);insert.setString(16,"LEGACY_INSTANCE");insert.executeUpdate();
            }
            s.execute("PRAGMA user_version=11");c.commit();
        }
    }

    @Test void constructorUpgradesRealV11TablePreservesBallotAndEnforcesWithdrawalChecksAfterRestart()throws Exception{
        createLiteralV11(false);List<List<String>> before;
        try(var c=open()){
            assertEquals("11",scalar(c,"PRAGMA user_version"));
            before=rows(c,"SELECT id,kind,choice_id,revision,provenance FROM story_choice_log ORDER BY seq");
            assertEquals(List.of(List.of("v11:ballot","BALLOT","yes","1","LEGACY_INSTANCE")),before);
        }
        List<List<String>> upgraded;
        try(var store=new SqliteStore(database())){
            upgraded=store.transaction(c->{
                assertEquals("12",scalar(c,"PRAGMA user_version"));
                assertEquals(before,rows(c,"SELECT id,kind,choice_id,revision,provenance FROM story_choice_log ORDER BY seq"));
                assertTrue(scalar(c,"SELECT sql FROM sqlite_master WHERE type='table' AND name='story_choice_log'").contains("WITHDRAWAL"));
                assertTrue(rows(c,"PRAGMA foreign_key_check").isEmpty());
                return rows(c,"SELECT * FROM story_choice_log ORDER BY seq");
            });
        }
        try(var store=new SqliteStore(database())){
            store.transaction(c->{
                assertEquals("12",scalar(c,"PRAGMA user_version"));
                assertEquals(upgraded,rows(c,"SELECT * FROM story_choice_log ORDER BY seq"));
                assertTrue(rows(c,"PRAGMA foreign_key_check").isEmpty());
                assertThrows(SQLException.class,()->execute(c,"INSERT INTO story_choice_log(id,instance_id,source_event_id,story_id,story_version,node_id,kind,actor_key,player_id,nation_id,scope_key,revision,choice_id,chosen_at,committed_by,provenance) VALUES('bad-choice','"+INSTANCE+"','"+EVENT+"','v11-story','1','vote','WITHDRAWAL','player:"+PLAYER+"','"+PLAYER+"','north','world',2,'yes','"+TIME+"','"+PLAYER+"','LIVE')"));
                assertThrows(SQLException.class,()->execute(c,"INSERT INTO story_choice_log(id,instance_id,source_event_id,story_id,story_version,node_id,kind,actor_key,player_id,nation_id,scope_key,revision,choice_id,chosen_at,committed_by,provenance) VALUES('bad-provenance','"+INSTANCE+"','"+EVENT+"','v11-story','1','vote','WITHDRAWAL','player:"+PLAYER+"','"+PLAYER+"','north','world',2,NULL,NULL,NULL,'LEGACY_INSTANCE')"));
                assertThrows(SQLException.class,()->execute(c,"INSERT INTO story_choice_log(id,instance_id,source_event_id,story_id,story_version,node_id,kind,actor_key,player_id,nation_id,scope_key,revision,choice_id,chosen_at,committed_by,provenance) VALUES('bad-time','"+INSTANCE+"','"+EVENT+"','v11-story','1','vote','WITHDRAWAL','player:"+PLAYER+"','"+PLAYER+"','north','world',2,NULL,NULL,NULL,'LIVE')"));
                execute(c,"INSERT INTO story_choice_log(id,instance_id,source_event_id,story_id,story_version,node_id,kind,actor_key,player_id,nation_id,scope_key,revision,choice_id,chosen_at,committed_by,provenance) VALUES('v12:withdrawal','"+INSTANCE+"','"+EVENT+"','v11-story','1','vote','WITHDRAWAL','player:"+PLAYER+"','"+PLAYER+"','north','world',2,NULL,'"+TIME+"','"+PLAYER+"','LIVE')");
                assertEquals("WITHDRAWAL",scalar(c,"SELECT kind FROM story_choice_log WHERE id='v12:withdrawal'"));
                assertTrue(rows(c,"PRAGMA foreign_key_check").isEmpty());return null;
            });
        }
    }

    @Test void invalidV11ReferenceRollsBackRebuildIndexesAndVersion()throws Exception{
        createLiteralV11(true);Map<String,String> schema;List<List<String>> rows;
        try(var c=open()){assertEquals("11",scalar(c,"PRAGMA user_version"));schema=schema(c);rows=rows(c,"SELECT * FROM story_choice_log ORDER BY seq");}
        assertThrows(IllegalStateException.class,()->{try(var ignored=new SqliteStore(database())){fail("The invalid historical reference must abort migration");}});
        try(var c=open()){
            assertEquals("11",scalar(c,"PRAGMA user_version"));assertEquals(schema,schema(c));
            assertEquals(rows,rows(c,"SELECT * FROM story_choice_log ORDER BY seq"));
            assertEquals("0",scalar(c,"SELECT COUNT(*) FROM sqlite_master WHERE name='story_choice_log_v11'"));
            assertEquals("2",scalar(c,"SELECT COUNT(*) FROM sqlite_master WHERE name IN ('story_choice_player','story_choice_scope')"));
        }
    }

    private static void execute(Connection c,String sql)throws SQLException{try(var s=c.createStatement()){s.execute(sql);}}
    private static String scalar(Connection c,String sql)throws SQLException{try(var s=c.createStatement();var r=s.executeQuery(sql)){return r.next()?r.getString(1):null;}}
    private static List<List<String>> rows(Connection c,String sql)throws SQLException{
        List<List<String>> result=new ArrayList<>();try(var s=c.createStatement();var r=s.executeQuery(sql)){int width=r.getMetaData().getColumnCount();while(r.next()){List<String> row=new ArrayList<>();for(int i=1;i<=width;i++)row.add(r.getString(i));result.add(row);}}return result;
    }
    private static Map<String,String> schema(Connection c)throws SQLException{Map<String,String> result=new TreeMap<>();for(var row:rows(c,"SELECT name,sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' ORDER BY name"))result.put(row.get(0),row.get(1));return result;}
}
