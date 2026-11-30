package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.*;
import dev.starcore.starcore.social.simulation.ActivityRewardService.ActivityRewardType;
import dev.starcore.starcore.social.simulation.SocialActivityService.*;
import dev.starcore.starcore.title.TitleService;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Actual frozen reward service, fake provider acknowledgements, separate-JVM ledger recovery. */
public final class ActivityRewardLedgerProbe {
  static final UUID HOST=new UUID(0,1),GUEST=new UUID(0,2);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  public static void main(String[] args)throws Exception {
    String phase=args[0],mode=args[1];Path folder=Path.of(args[2]);Files.createDirectories(folder);
    var plugin=mock(JavaPlugin.class);when(plugin.getDataFolder()).thenReturn(folder.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class));when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    DatabaseService database=null;
    if(mode.equals("sqlite")) {
      var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
      database=mock(DatabaseService.class);when(database.isRunning()).thenReturn(true);
      when(database.dataSource()).thenReturn(Optional.of(source));when(database.getConnection()).thenAnswer(inv->source.getConnection());
    }
    var service=new SocialActivityService();
    if(phase.equals("reject")) {
      boolean rejected=false;try{service.initialize(plugin,database);}catch(IllegalStateException expected){rejected=true;}
      require(rejected&&service.isRecoveryRequired()&&service.getAllActivities().isEmpty(),"Broken ledger rejects complete recovery");
    } else {
      service.initialize(plugin,database);
      if(phase.equals("old-write")) {
        String id=service.createParty(HOST,"Old completed party","");service.joinActivity(GUEST,id);service.startActivity(id);service.endActivity(id);
        Files.writeString(folder.resolve("activity.txt"),id);
      } else {
        String id=Files.readString(folder.resolve("activity.txt"));
        var reputation=mock(ReputationService.class);var influence=mock(SocialInfluenceService.class);
        var economy=mock(EconomyService.class);var titles=mock(TitleService.class);
        when(reputation.modifyReputation(any(),anyInt(),any())).thenReturn(CompletableFuture.completedFuture(true));
        when(economy.deposit(any(),any())).thenReturn(true);
        when(titles.unlockTitle(any(),any())).thenReturn(CompletableFuture.completedFuture(true));
        var rewards=new ActivityRewardService(plugin,reputation,influence,economy,titles,service);
        try {
          if(phase.equals("write")) {
            var receipt=rewards.grantHostReward(HOST,id,99999);receipt.deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
            var claim=service.getRewardClaim(id,HOST,Kind.HOST).orElseThrow();require(claim.fullyConfirmed(),"All fake providers independently confirmed");
            verify(economy).deposit(HOST,java.math.BigDecimal.valueOf(100));
            Files.writeString(folder.resolve("claim.txt"),claim.operationId().toString());
            var completion=service.getActivityCompletion(id).orElseThrow();
            var interrupted=service.prepareRewardClaim(new ActivityRewardClaim(UUID.randomUUID(),completion.completionId(),id,GUEST,Kind.PARTICIPATION,
                LocalDate.of(2026,11,29),false,1,0,Map.of(ActivityRewardType.MONEY,new Part(20,"",Status.PREPARED))));
            service.transitionReward(interrupted,ActivityRewardType.MONEY,Status.PREPARED,Status.DISPATCHED);
          } else if(phase.equals("read")) {
            var receipt=rewards.grantHostReward(HOST,id,1);receipt.deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
            var claim=service.getRewardClaim(id,HOST,Kind.HOST).orElseThrow();
            require(claim.fullyConfirmed()&&claim.operationId().toString().equals(Files.readString(folder.resolve("claim.txt"))),"Original plan and provider confirmations retained");
            var interrupted=service.getRewardClaim(id,GUEST,Kind.PARTICIPATION).orElseThrow();
            try(var delivery=new ActivityRewardDelivery(service,Runnable::run)) {
              var unresolved=delivery.deliver(interrupted,(type,part)->{throw new AssertionError("Unknown dispatched reward replayed");});
              require(unresolved.get(ActivityRewardType.MONEY).toCompletableFuture().isCompletedExceptionally(),"In-flight crash remains unconfirmed");
            }
            verifyNoInteractions(reputation,influence,economy,titles);
            require(service.getRewardClaims(HOST,"",100).size()==1&&service.getRewardClaims(GUEST,"",100).size()==1,"Original player scopes preserved");
          } else throw new IllegalArgumentException(phase);
        } finally {rewards.close();}
      }
    }
    service.close();
    System.out.println("{\"verified\":true,\"phase\":\""+phase+"\",\"server_started\":false}");
  }
}
