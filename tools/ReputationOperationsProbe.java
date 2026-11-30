package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.*;
import dev.starcore.starcore.social.simulation.ActivityRewardService.ActivityRewardType;
import dev.starcore.starcore.social.simulation.ReputationOperations.*;
import dev.starcore.starcore.social.simulation.ReputationService.ReputationReason;
import dev.starcore.starcore.title.TitleService;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Executes actual provider/consumer recovery from independent frozen-JAR JVMs. */
public class ReputationOperationsProbe {
  static final UUID PLAYER=new UUID(0,1), HOST=new UUID(0,2), OP=new UUID(0,3);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  static Request request(){return new Request(OP,PLAYER,10,ReputationReason.VOLUNTEER_WORK);}
  public static void main(String[] args) throws Exception {
    String phase=args[0]; Path root=Path.of(args[1]); boolean sql=Boolean.parseBoolean(args[2]); Files.createDirectories(root);
    JavaPlugin plugin=mock(JavaPlugin.class); when(plugin.getDataFolder()).thenReturn(root.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class));when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    DatabaseService database=null;
    if(sql){database=mock(DatabaseService.class);var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+root.resolve("reputation.db"));when(database.isRunning()).thenReturn(true);when(database.dataSource()).thenReturn(Optional.of(source));}
    if(phase.equals("reject")) {
      boolean rejected=false;try{new ReputationServiceImpl(plugin,database).shutdown();}catch(IllegalStateException expected){rejected=true;}
      require(rejected,"Corrupt receipt rejects complete authority");
    }else{
      var service=new ReputationServiceImpl(plugin,database);
      try{
        if(phase.startsWith("reward-")) reward(phase,root,plugin,service);
        else switch(phase){
          case "legacy-read" -> {require(service.getReputation(PLAYER)==7,"Legacy balance retained");require(service.getHistoryEntries(PLAYER,100).toString().equals(Files.readString(root.resolve("legacy-history.txt"))),"Every original legacy history field retained");require(service.findReputationOperation(OP).isEmpty(),"No invented old operation");}
          case "write" -> {
            require(service.getReputation(PLAYER)==7,"Start from frozen legacy balance");
            var receipt=service.modifyReputationOnce(request()).get(5,TimeUnit.SECONDS);
            require(receipt.change().newValue()==17&&receipt.change().amount()==10,"Requested and applied values");
            Files.writeString(root.resolve("receipt-time.txt"),Long.toString(receipt.change().timestamp()));
            service.modifyReputation(PLAYER,3,ReputationReason.VOLUNTEER_WORK).join();
            require(service.modifyReputationOnce(request()).join().equals(receipt),"Retry returns prior evidence");
            require(service.getReputation(PLAYER)==20&&service.getHistoryEntries(PLAYER,100).size()==4,"One operation only");
            require(service.getHistoryEntries(PLAYER,100).subList(2,4).toString().equals(Files.readString(root.resolve("legacy-history.txt"))),"Original history unchanged by operation write");
          }
          case "read", "read-after-old" -> {
            var receipt=service.findReputationOperation(OP).orElseThrow().requireRequest(request());
            require(receipt.change().timestamp()==Long.parseLong(Files.readString(root.resolve("receipt-time.txt"))),"Original receipt time");
            require(receipt.change().newValue()==17,"Receipt independent of current balance");
            require(service.modifyReputationOnce(request()).join().equals(receipt),"Restart retry returns exact receipt");
            require(service.getReputation(PLAYER)==(phase.equals("read")?20:21),"No double application after later changes");
            require(service.getHistoryEntries(PLAYER,100).size()==(phase.equals("read")?4:5),"No duplicate history");
            var history=service.getHistoryEntries(PLAYER,100);require(history.subList(history.size()-2,history.size()).toString().equals(Files.readString(root.resolve("legacy-history.txt"))),"Original history unchanged after reopening");
          }
          case "conflict" -> {
            boolean failed=false;try{service.modifyReputationOnce(new Request(OP,HOST,10,request().reason())).join();}catch(CompletionException expected){failed=true;}
            require(failed,"Conflicting request rejected");require(service.getReputation(PLAYER)==20&&service.getReputation(HOST)==0,"No conflict mutation");
          }
          default -> throw new IllegalArgumentException(phase);
        }
      }finally{service.shutdown();}
    }
    System.out.println("{\"verified\":true,\"server_started\":false}");
  }
  static void reward(String phase,Path root,JavaPlugin plugin,ReputationServiceImpl reputation)throws Exception{
    var activities=new SocialActivityService();activities.initialize(plugin,null);String id;
    ReputationService provider=reputation;
    if(phase.equals("reward-write")){
      id=activities.createParty(HOST,"Durable receipt","");activities.joinActivity(PLAYER,id);activities.startActivity(id);activities.endActivity(id);
      var completion=activities.getActivityCompletion(id).orElseThrow();activities.prepareRewardClaim(new ActivityRewardClaim(UUID.randomUUID(),completion.completionId(),id,PLAYER,Kind.PARTICIPATION,LocalDate.now(),false,1,0,Map.of(ActivityRewardType.REPUTATION,new Part(10,"",Status.PREPARED))));
      Files.writeString(root.resolve("activity-id.txt"),id);
      var lost=mock(ReputationOperations.class);when(lost.modifyReputationOnce(any())).thenAnswer(inv->reputation.modifyReputationOnce(inv.getArgument(0)).thenApply(receipt->{throw new IllegalStateException("Lost acknowledgement after actual commit");}));provider=lost;
    }else id=Files.readString(root.resolve("activity-id.txt"));
    try(var rewards=new ActivityRewardService(plugin,provider,mock(SocialInfluenceService.class),mock(EconomyService.class),mock(TitleService.class),activities)){
      if(phase.equals("reward-write")){
        boolean failed=false;try{rewards.grantParticipationReward(PLAYER,id).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);}catch(ExecutionException expected){failed=true;}
        require(failed,"Lost acknowledgement remains unresolved");require(activities.getRewardClaim(id,PLAYER,Kind.PARTICIPATION).orElseThrow().parts().get(ActivityRewardType.REPUTATION).status()==Status.UNKNOWN,"Unknown persisted");
      }else{
        var receipt=rewards.getReputationDeliveryReceipt(id,PLAYER,Kind.PARTICIPATION).orElseThrow();require(receipt.change().amount()==10,"Independent actual applied evidence");
        require(rewards.reconcileReputationReward(id,PLAYER,Kind.PARTICIPATION),"Exact receipt settles uncertain reward");
        rewards.grantParticipationReward(PLAYER,id).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
        require(activities.getRewardClaim(id,PLAYER,Kind.PARTICIPATION).orElseThrow().fullyConfirmed(),"Reconciled state retained");
      }
      require(reputation.getReputation(PLAYER)==10&&reputation.getHistoryEntries(PLAYER,100).size()==1,"Provider never invoked twice");
    }finally{activities.close();}
  }
}
