package dev.starcore.starcore.social.simulation;
import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Read-only queries against retained frozen-JAR ledger copies, no payout service constructed. */
public final class ActivityRewardAuditProbe {
  static final UUID HOST=new UUID(0,1),GUEST=new UUID(0,2);
  static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
  public static void main(String[] args)throws Exception {
    String mode=args[0];Path folder=Path.of(args[1]);
    var plugin=mock(JavaPlugin.class);when(plugin.getDataFolder()).thenReturn(folder.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class));when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    DatabaseService database=null;
    if(mode.equals("sqlite")) {
      var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
      database=mock(DatabaseService.class);when(database.isRunning()).thenReturn(true);
      when(database.dataSource()).thenReturn(Optional.of(source));when(database.getConnection()).thenAnswer(inv->source.getConnection());
    }
    try(var activities=new SocialActivityService()) {
      activities.initialize(plugin,database);String id=Files.readString(folder.resolve("activity.txt"));
      var before=activities.getRewardClaim(id,GUEST,Kind.PARTICIPATION).orElseThrow();
      var pending=activities.getUncertainRewardClaims("",1);
      require(pending.size()==1&&pending.getFirst().equals(before)&&before.needsReconciliation(),"Only stored unresolved guest claim selected");
      require(activities.getUncertainRewardClaims(SocialActivityService.rewardAuditCursor(before),100).isEmpty(),"Cursor reaches end without repeating claim");
      require(activities.getRewardClaims(HOST,"",100).size()==1&&activities.getRewardClaims(HOST,"",100).getFirst().fullyConfirmed(),"Host's confirmed evidence retained separately");
      require(activities.getRewardClaim(id,GUEST,Kind.PARTICIPATION).orElseThrow().equals(before),"No query changes provider status or original plan");
    }
    System.out.println("{\"verified\":true,\"server_started\":false}");
  }
}
