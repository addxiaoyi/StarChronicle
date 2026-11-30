import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.social.simulation.SocialActivityService;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.function.*;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Existing-table activity recovery on frozen old/current products with no server startup. */
public final class SocialActivitySqlProbe {
  static final UUID HOST=new UUID(0,1),GUEST=new UUID(0,2),THIRD=new UUID(0,3);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  static Object query(SQLiteDataSource source,String sql,Function<ResultSet,Object> mapper,Object[] params)throws Exception {
    try(var c=source.getConnection();var s=c.prepareStatement(sql)) {
      for(int i=0;i<params.length;i++)s.setObject(i+1,params[i]);
      try(var r=s.executeQuery()){return mapper.apply(r);}
    }
  }
  static SocialActivityService open(JavaPlugin plugin,DatabaseService database){var service=new SocialActivityService();service.initialize(plugin,database);return service;}
  public static void main(String[] args)throws Exception {
    String phase=args[0];Path folder=Path.of(args[1]);Files.createDirectories(folder);
    var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
    var database=mock(DatabaseService.class);var plugin=mock(JavaPlugin.class);var server=mock(Server.class);
    when(plugin.getServer()).thenReturn(server);when(plugin.getLogger()).thenReturn(Logger.getLogger("activity-sql-offline"));
    when(database.isRunning()).thenReturn(true);when(database.dataSource()).thenReturn(Optional.of(source));
    when(database.getConnection()).thenAnswer(inv->source.getConnection());
    when(database.execute(anyString())).thenAnswer(inv->{try(var c=source.getConnection();var s=c.createStatement()){return s.execute(inv.getArgument(0));}});
    when(database.query(anyString(),any())).thenAnswer(inv->query(source,inv.getArgument(0),inv.getArgument(1),new Object[0]));
    when(database.query(anyString(),any(),any(Object[].class))).thenAnswer(inv->query(source,inv.getArgument(0),inv.getArgument(1),(Object[])inv.getRawArguments()[2]));
    if(phase.equals("reject")) {
      var service=new SocialActivityService();boolean rejected=false;
      try{service.initialize(plugin,database);}catch(IllegalStateException expected){rejected=true;}
      require(rejected&&service.isRecoveryRequired()&&service.getAllActivities().isEmpty(),"Whole invalid candidate rejected without publication");
      rejected=false;try{service.createParty(HOST,"must-not-write","");}catch(IllegalStateException expected){rejected=true;}
      require(rejected,"Rejected recovery cannot mutate");service.close();
    } else {
      var service=open(plugin,database);
      if(phase.equals("old-write")) {
        try(var bukkit=mockStatic(Bukkit.class)) {
          String party=service.createParty(HOST,"legacy-party","");
          String contest=service.createCompetition(HOST,"legacy-quiz","",SocialActivityService.CompetitionType.QUIZ);
          require(service.joinActivity(GUEST,party),"Legacy member committed");
          Files.write(folder.resolve("legacy-ids.txt"),List.of(party,contest));
        }
      } else {
        List<String> old=Files.readAllLines(folder.resolve("legacy-ids.txt"));
        switch(phase) {
          case "upgrade" -> {
            require(service.getAllActivities().size()==2,"Both old activities recovered");
            require(service.getActivity(old.get(1)).orElseThrow().metadata().isEmpty(),"Missing old competition type not invented");
            require(service.getActivity(old.get(0)).orElseThrow().metadata().containsKey("retained"),"Original metadata recovered");
            require(service.joinActivity(THIRD,old.get(0)),"New member added");
            require(service.startActivity(old.get(0)),"Activity started");
            require(service.leaveActivity(THIRD,old.get(0)),"Only new member removed");
            String fresh=service.createCompetition(HOST,"fresh-quiz","",SocialActivityService.CompetitionType.QUIZ);
            Files.writeString(folder.resolve("new-id.txt"),fresh);
            service.endActivity(old.get(0));
          }
          case "reopen" -> {
            require(service.getAllActivities().size()==2,"Archived party not republished");
            require(service.getActivity(old.get(0)).isEmpty(),"Ended activity stays ended");
            require(service.getActivity(Files.readString(folder.resolve("new-id.txt"))).orElseThrow().metadata().equals(Map.of("type","QUIZ")),"New competition type survived restart");
            require(service.getActivity(old.get(1)).orElseThrow().participants().equals(Set.of(HOST)),"Original competition membership retained");
          }
          case "stale" -> {
            var stale=open(plugin,database);require(service.joinActivity(GUEST,old.get(1)),"First authority committed");
            boolean rejected=false;try{stale.leaveActivity(HOST,old.get(1));}catch(IllegalStateException expected){rejected=true;}
            require(rejected&&stale.isRecoveryRequired(),"Stale writer quarantined");
            require(service.leaveActivity(GUEST,old.get(1)),"Temporary member removed");stale.close();
          }
          default -> throw new IllegalArgumentException(phase);
        }
      }
      service.close();
    }
    System.out.println("{\"phase\":\""+phase+"\",\"verified\":true,\"server_started\":false}");
  }
}
