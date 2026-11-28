import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.social.simulation.SocialActivityService;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Actual frozen product JARs; isolated SQLite copy, mocked Bukkit, no server startup. */
public final class SocialActivityLifecycleProbe {
  static final UUID HOST=new UUID(0,1),GUEST=new UUID(0,2);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  static Object query(SQLiteDataSource source,String sql,Function<ResultSet,Object> mapper,Object[] params)throws Exception {
    try(var connection=source.getConnection();var statement=connection.prepareStatement(sql)) {
      for(int i=0;i<params.length;i++)statement.setObject(i+1,params[i]);
      try(var result=statement.executeQuery()){return mapper.apply(result);}
    }
  }
  static boolean failure(CompletableFuture<?> result,String expected) {
    try{result.join();return false;}catch(RuntimeException failure){
      Throwable cause=failure;while(cause instanceof CompletionException)cause=cause.getCause();
      return cause.getMessage()!=null&&cause.getMessage().contains(expected);
    }
  }
  public static void main(String[] args)throws Exception {
    String phase=args[0];Path folder=Path.of(args[1]);Files.createDirectories(folder);
    var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
    var database=mock(DatabaseService.class);var plugin=mock(JavaPlugin.class);var server=mock(Server.class);
    when(plugin.getServer()).thenReturn(server);when(plugin.getLogger()).thenReturn(Logger.getLogger("activity-offline"));
    when(database.isRunning()).thenReturn(true);when(database.dataSource()).thenReturn(Optional.of(source));
    when(database.getConnection()).thenAnswer(inv->source.getConnection());
    when(database.execute(anyString())).thenAnswer(inv->{try(var connection=source.getConnection();var statement=connection.createStatement()){return statement.execute(inv.getArgument(0));}});
    when(database.query(anyString(),any())).thenAnswer(inv->query(source,inv.getArgument(0),inv.getArgument(1),new Object[0]));
    when(database.query(anyString(),any(),any(Object[].class))).thenAnswer(inv->query(source,inv.getArgument(0),inv.getArgument(1),(Object[])inv.getRawArguments()[2]));
    var operation=new AtomicReference<Supplier<Boolean>>();var reply=new CompletableFuture<Boolean>();
    when(database.executeQueryAsync(any())).thenAnswer(inv->{operation.set(inv.getArgument(0));return reply;});
    var service=new SocialActivityService();service.initialize(plugin,database);
    if(phase.equals("old-write")) {
      try(var bukkit=mockStatic(Bukkit.class)) {
        String party=service.createParty(HOST,"legacy-party","");
        String contest=service.createCompetition(HOST,"legacy-quiz","",SocialActivityService.CompetitionType.QUIZ);
        require(service.joinActivity(GUEST,party),"Legacy join committed");
        Files.write(folder.resolve("legacy-ids.txt"),List.of(party,contest));
      }
    } else {
      List<String> old=Files.readAllLines(folder.resolve("legacy-ids.txt"));
      require(service.getActivity(old.get(0)).orElseThrow().participants().equals(Set.of(HOST,GUEST)),"Original membership retained");
      require(service.getActivity(old.get(1)).orElseThrow().participants().equals(Set.of(HOST)),"Original competition retained");
      switch(phase) {
        case "read" -> {require(service.getAllActivities().size()==2,"Exactly two recovered activities");service.close();}
        case "queued" -> {
          var future=service.createPartyAsync(HOST,"must-not-write","");service.close();
          require(failure(future,"before storage admission"),"Queued result explicitly retired");
          boolean blocked=false;try{operation.get().get();}catch(CancellationException expected){blocked=true;}
          require(blocked,"Queued supplier never reaches SQL");reply.complete(true);
          require(service.getAllActivities().size()==2,"Late callback did not publish");
          boolean reopenBlocked=false;try{service.initialize(plugin,database);}catch(IllegalStateException expected){reopenBlocked=true;}
          require(reopenBlocked,"Closed instance cannot revive");
        }
        case "committed" -> {
          var future=service.createPartyAsync(HOST,"late-committed","");require(operation.get().get(),"Actual SQL committed");
          service.close();require(failure(future,"may have committed"),"Result does not imply rollback");
          reply.complete(true);require(service.getAllActivities().size()==2,"Retired authority did not publish new row");
        }
        case "reopen" -> {
          require(service.getAllActivities().size()==3,"Independent process sees admitted commit");
          require(service.getAllActivities().stream().anyMatch(a->a.name().equals("late-committed")),"Original admitted data recovered");
          require(service.getAllActivities().stream().noneMatch(a->a.name().equals("must-not-write")),"Queued data absent");
          service.close();
        }
        default -> throw new IllegalArgumentException(phase);
      }
    }
    System.out.println("{\"phase\":\""+phase+"\",\"verified\":true,\"server_started\":false}");
  }
}
