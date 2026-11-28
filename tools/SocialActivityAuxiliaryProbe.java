package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.social.simulation.SocialActivityService.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Old/new packaged SQL activity services only; no Minecraft server or world. */
public final class SocialActivityAuxiliaryProbe {
  static final UUID HOST=new UUID(0,1),INVITED=new UUID(0,2),APPLICANT=new UUID(0,3);
  static void require(boolean condition,String message){if(!condition)throw new AssertionError(message);}
  static SocialActivityService open(JavaPlugin plugin,DatabaseService database){var result=new SocialActivityService();result.initialize(plugin,database);return result;}
  public static void main(String[] args)throws Exception {
    String phase=args[0];Path folder=Path.of(args[1]);Files.createDirectories(folder);
    var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
    var database=mock(DatabaseService.class);var plugin=mock(JavaPlugin.class);
    when(plugin.getServer()).thenReturn(mock(Server.class));when(plugin.getLogger()).thenReturn(Logger.getLogger("activity-auxiliary-offline"));
    when(database.isRunning()).thenReturn(true);when(database.dataSource()).thenReturn(Optional.of(source));
    when(database.getConnection()).thenAnswer(inv->source.getConnection());
    if(phase.equals("reject")) {
      var rejected=new SocialActivityService();boolean failed=false;
      try{rejected.initialize(plugin,database);}catch(IllegalStateException expected){failed=true;}
      require(failed&&rejected.isRecoveryRequired()&&rejected.getAllActivities().isEmpty(),"Broken auxiliary authority rejected completely");rejected.close();
    } else {
      var service=open(plugin,database);
      if(phase.equals("old-write")) {
        String id=service.createParty(HOST,"legacy","");service.inviteToActivity(HOST,INVITED,id);
        Files.writeString(folder.resolve("legacy-id.txt"),id);
      } else {
        String legacy=Files.readString(folder.resolve("legacy-id.txt"));
        switch(phase) {
          case "upgrade" -> {
            require(!service.hasRecordedAuxiliaryHistory(legacy),"Old format has no complete invitation evidence");
            require(service.getActivity(legacy).orElseThrow().invited().isEmpty(),"Old unrecorded invitation was not invented");
            service.inviteToActivity(HOST,INVITED,legacy);
            String fresh=service.createParty(HOST,"fresh","");service.inviteToActivity(HOST,INVITED,fresh);
            require(service.hasRecordedAuxiliaryHistory(fresh),"New history is recorded");Files.writeString(folder.resolve("new-id.txt"),fresh);
            service.close();
            var store=new SocialActivitySqlStore(database);SocialActivity a=store.load().get(fresh);
            require(store.save(new SocialActivity(a.id(),a.name(),a.description(),a.type(),a.host(),a.startTime(),a.duration(),a.participants(),Set.of(APPLICANT),a.invited(),a.status(),a.maxParticipants(),a.metadata())),"Application persisted by actual store");
          }
          case "reopen" -> {
            String fresh=Files.readString(folder.resolve("new-id.txt"));
            require(!service.hasRecordedAuxiliaryHistory(legacy),"Legacy provenance survives restart");
            require(service.hasRecordedAuxiliaryHistory(fresh),"New provenance survives restart");
            for(String id:List.of(legacy,fresh))require(service.getActivity(id).orElseThrow().invited().equals(Set.of(INVITED)),"Invitation survived independent process");
            require(service.getActivity(fresh).orElseThrow().applicants().equals(Set.of(APPLICANT)),"Application survived independent process");
          }
          case "cancel" -> {service.cancelActivity(legacy);require(service.getActivity(legacy).isEmpty(),"Cancelled activity retired");}
          case "terminal" -> {
            require(service.getActivity(legacy).isEmpty(),"Cancellation survives restart");
            String fresh=Files.readString(folder.resolve("new-id.txt"));require(service.getActivity(fresh).orElseThrow().applicants().equals(Set.of(APPLICANT)),"Other activity untouched");
          }
          default -> throw new IllegalArgumentException(phase);
        }
      }
      service.close();
    }
    System.out.println("{\"phase\":\""+phase+"\",\"verified\":true,\"server_started\":false}");
  }
}
