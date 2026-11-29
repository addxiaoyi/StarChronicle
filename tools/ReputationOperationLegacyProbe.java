package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import java.nio.file.*;
import java.util.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Uses only the pre-operation public reputation API. */
public class ReputationOperationLegacyProbe {
  public static void main(String[] args) throws Exception {
    String phase=args[0]; Path root=Path.of(args[1]); boolean sql=Boolean.parseBoolean(args[2]); Files.createDirectories(root);
    JavaPlugin plugin=mock(JavaPlugin.class); when(plugin.getDataFolder()).thenReturn(root.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class)); when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    DatabaseService database=null;
    if(sql){database=mock(DatabaseService.class);var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+root.resolve("reputation.db"));when(database.isRunning()).thenReturn(true);when(database.dataSource()).thenReturn(Optional.of(source));}
    if(phase.equals("reject")) {
      boolean rejected=false;try {new ReputationServiceImpl(plugin,database).shutdown();} catch(IllegalStateException expected){rejected=true;}
      if(!rejected)throw new AssertionError("Old file reader must reject operation schema");
    } else {
      var service=new ReputationServiceImpl(plugin,database);
      try {
        if(phase.equals("write")){
          service.modifyReputation(new UUID(0,1),5,ReputationService.ReputationReason.VOLUNTEER_WORK).join();
          service.modifyReputation(new UUID(0,1),2,ReputationService.ReputationReason.VOLUNTEER_WORK).join();
          if(service.getReputation(new UUID(0,1))!=7)throw new AssertionError("Legacy balance");
          Files.writeString(root.resolve("legacy-history.txt"),service.getHistoryEntries(new UUID(0,1),100).toString());
        }else{
          if(!sql||service.getReputation(new UUID(0,1))!=20)throw new AssertionError("Old SQL reader");
          service.modifyReputation(new UUID(0,1),1,ReputationService.ReputationReason.VOLUNTEER_WORK).join();
        }
      }finally{service.shutdown();}
    }
    System.out.println("{\"verified\":true,\"server_started\":false}");
  }
}
