package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.*;
import dev.starcore.starcore.social.simulation.ActivityRewardService.ActivityRewardType;
import dev.starcore.starcore.title.TitleService;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Frozen provider JAR and real SQLite activity ledger; no Minecraft runtime. */
public class ReputationSqlActivityProbe {
  static final UUID PLAYER=new UUID(0,1), HOST=new UUID(0,2);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  static DatabaseService database(Path path)throws Exception{
    var result=mock(DatabaseService.class);var source=new SQLiteDataSource();
    source.setUrl("jdbc:sqlite:"+path);when(result.isRunning()).thenReturn(true);
    when(result.dataSource()).thenReturn(Optional.of(source));
    when(result.getConnection()).thenAnswer(inv->source.getConnection());return result;
  }
  public static void main(String[] args)throws Exception{
    String phase=args[0];Path root=Path.of(args[1]);boolean providerSql=Boolean.parseBoolean(args[2]);
    Files.createDirectories(root);var plugin=mock(JavaPlugin.class);
    when(plugin.getDataFolder()).thenReturn(root.toFile());when(plugin.getServer()).thenReturn(mock(Server.class));
    when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    var reputation=new ReputationServiceImpl(plugin,providerSql?database(root.resolve("reputation.db")):null);
    var activities=new SocialActivityService();activities.initialize(plugin,database(root.resolve("activity.db")));
    try{
      ReputationService provider=reputation;String id;
      if(phase.equals("write")){
        id=activities.createParty(HOST,"SQLite reconciliation","");activities.joinActivity(PLAYER,id);
        activities.startActivity(id);activities.endActivity(id);
        var completion=activities.getActivityCompletion(id).orElseThrow();
        activities.prepareRewardClaim(new ActivityRewardClaim(UUID.randomUUID(),completion.completionId(),id,PLAYER,Kind.PARTICIPATION,LocalDate.now(),false,1,0,Map.of(ActivityRewardType.REPUTATION,new Part(10,"",Status.PREPARED))));
        Files.writeString(root.resolve("activity-id.txt"),id);
        var lost=mock(ReputationOperations.class);
        when(lost.modifyReputationOnce(any())).thenAnswer(inv->reputation.modifyReputationOnce(inv.getArgument(0)).thenApply(receipt->{throw new IllegalStateException("Lost acknowledgement after durable commit");}));
        provider=lost;
      }else id=Files.readString(root.resolve("activity-id.txt"));
      try(var rewards=new ActivityRewardService(plugin,provider,mock(SocialInfluenceService.class),mock(EconomyService.class),mock(TitleService.class),activities)){
        if(phase.equals("write")){
          boolean failed=false;try{rewards.grantParticipationReward(PLAYER,id).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);}catch(ExecutionException expected){failed=true;}
          require(failed,"Committed provider with lost acknowledgement remains unresolved");
          require(activities.getRewardClaim(id,PLAYER,Kind.PARTICIPATION).orElseThrow().parts().get(ActivityRewardType.REPUTATION).status()==Status.UNKNOWN,"SQL ledger retains unknown");
        }else{
          var before=activities.getRewardClaim(id,PLAYER,Kind.PARTICIPATION).orElseThrow();
          require(before.parts().get(ActivityRewardType.REPUTATION).status()==(phase.equals("reconcile")?Status.UNKNOWN:Status.CONFIRMED),"Original SQL state recovered");
          var receipt=rewards.getReputationDeliveryReceipt(id,PLAYER,Kind.PARTICIPATION).orElseThrow();
          require(receipt.change().amount()==10&&receipt.request().playerId().equals(PLAYER),"Exact independent receipt");
          require(activities.getRewardClaim(id,PLAYER,Kind.PARTICIPATION).orElseThrow().equals(before),"Query leaves activity unchanged");
          require(rewards.reconcileReputationReward(id,PLAYER,Kind.PARTICIPATION),"SQL activity confirms exact receipt");
          rewards.grantParticipationReward(PLAYER,id).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
          require(activities.getRewardClaim(id,PLAYER,Kind.PARTICIPATION).orElseThrow().fullyConfirmed(),"SQL state confirmed");
        }
        require(reputation.getReputation(PLAYER)==10&&reputation.getHistoryEntries(PLAYER,100).size()==1,"No repeat award");
      }
    }finally{activities.close();reputation.shutdown();}
    System.out.println("{\"verified\":true,\"server_started\":false}");
  }
}
