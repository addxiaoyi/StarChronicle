package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.social.simulation.SocialActivityService.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Separate-JVM upgrade and completion recovery against frozen products; no Minecraft server. */
public final class ActivityCompletionProbe {
  static final UUID HOST=new UUID(0,1),GUEST=new UUID(0,2);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  public static void main(String[] args)throws Exception {
    String phase=args[0],mode=args[1];Path folder=Path.of(args[2]);Files.createDirectories(folder);
    DatabaseService database=null;JavaPlugin plugin=null;
    if(mode.equals("sqlite")) {
      var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
      database=mock(DatabaseService.class);when(database.isRunning()).thenReturn(true);
      when(database.dataSource()).thenReturn(Optional.of(source));when(database.getConnection()).thenAnswer(inv->source.getConnection());
    } else {
      plugin=mock(JavaPlugin.class);when(plugin.getDataFolder()).thenReturn(folder.toFile());
      when(plugin.getServer()).thenReturn(mock(Server.class));when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    }
    var service=new SocialActivityService();
    if(phase.equals("reject")) {
      boolean rejected=false;try{service.initialize(plugin,database);}catch(IllegalStateException expected){rejected=true;}
      require(rejected&&service.isRecoveryRequired()&&service.getAllActivities().isEmpty(),"Broken completion rejects whole recovery");
    } else {
      service.initialize(plugin,database);
      switch(phase) {
        case "old-write" -> {
          String id=service.createCompetition(HOST,"Legacy quiz","",CompetitionType.QUIZ);
          service.joinActivity(GUEST,id);service.startActivity(id);service.endActivity(id);
          Files.writeString(folder.resolve("legacy.txt"),id);
        }
        case "new-write" -> {
          String legacy=Files.readString(folder.resolve("legacy.txt"));
          require(service.getActivityCompletion(legacy).isEmpty(),"Old end is not new eligibility");
          String id=service.createCompetition(HOST,"New quiz","",CompetitionType.QUIZ);
          require(service.joinActivity(GUEST,id)&&service.startActivity(id),"Actual activity runs");
          require(service.finishCompetition(HOST,id,List.of(GUEST,HOST)),"Host freezes final result");
          var completion=service.getActivityCompletion(id).orElseThrow();
          Files.writeString(folder.resolve("new.txt"),id);
          Files.writeString(folder.resolve("completion.txt"),completion.completionId()+"\n"+completion.completedAt());
        }
        case "read" -> {
          String id=Files.readString(folder.resolve("new.txt"));
          var completion=service.getActivityCompletion(id).orElseThrow();
          require(Files.readString(folder.resolve("completion.txt")).equals(completion.completionId()+"\n"+completion.completedAt()),"Exact identity and time survive restart");
          require(completion.activity().participants().equals(Set.of(HOST,GUEST))&&completion.rankOf(GUEST)==1&&completion.rankOf(HOST)==2,"Frozen member and ranking authority");
          require(service.getAllActivities().isEmpty()&&service.getPlayerActivities(HOST).isEmpty(),"Ended activity remains archived");
          require(!service.finishCompetition(HOST,id,List.of(HOST,GUEST)),"Result cannot be replaced");
          require(service.getActivityCompletion(Files.readString(folder.resolve("legacy.txt"))).isEmpty(),"Old ended row remains unverified");
        }
        default -> throw new IllegalArgumentException(phase);
      }
    }
    service.close();
    System.out.println("{\"verified\":true,\"phase\":\""+phase+"\",\"server_started\":false}");
  }
}
