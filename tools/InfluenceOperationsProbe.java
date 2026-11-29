package dev.starcore.starcore.social.simulation;
import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.*;
import dev.starcore.starcore.social.simulation.ActivityRewardService.ActivityRewardType;
import dev.starcore.starcore.social.simulation.SocialInfluenceOperations.*;
import dev.starcore.starcore.title.TitleService;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Frozen actual providers and file/SQLite activity consumers in independent JVMs. */
public class InfluenceOperationsProbe {
  static final UUID A=new UUID(0,1),B=new UUID(0,2),C=new UUID(0,3),OP=new UUID(0,4);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  static Request request(){return new Request(OP,A,20,"keyed source");}
  static void legacyHistory(Path root)throws Exception{
    if(!Files.exists(root.resolve("legacy-file-before.yml")))return;
    Map<?,?> old=new org.yaml.snakeyaml.Yaml().load(Files.readString(root.resolve("legacy-file-before.yml")));
    Map<?,?> current=new org.yaml.snakeyaml.Yaml().load(Files.readString(root.resolve("social-simulation/influence-state.yml")));
    List<?> history=(List<?>)old.get("history");
    require(((List<?>)current.get("history")).subList(0,history.size()).equals(history),"All original history fields retained");
  }
  static DatabaseService database(Path path)throws Exception{
    var d=mock(DatabaseService.class);var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+path);
    when(d.isRunning()).thenReturn(true);when(d.dataSource()).thenReturn(Optional.of(source));when(d.getConnection()).thenAnswer(inv->source.getConnection());return d;
  }
  public static void main(String[] args)throws Exception{
    String phase=args[0];Path root=Path.of(args[1]);boolean sql=Boolean.parseBoolean(args[2]);boolean sqlActivity=args.length>3&&Boolean.parseBoolean(args[3]);Files.createDirectories(root);
    var p=mock(JavaPlugin.class);when(p.getDataFolder()).thenReturn(root.toFile());when(p.getServer()).thenReturn(mock(Server.class));when(p.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    var graph=mock(RelationshipNetwork.class);when(graph.getFriends(A)).thenReturn(Set.of(B));when(graph.getFriends(B)).thenReturn(Set.of(C));
    DatabaseService database=sql?database(root.resolve("influence.db")):null;
    if(phase.equals("reject")){
      boolean failed=false;try{new SocialInfluenceServiceImpl(p,null,graph,database).shutdown();}catch(IllegalStateException expected){failed=true;}require(failed,"Corrupt operation must reject recovery");
    }else{
      var service=new SocialInfluenceServiceImpl(p,null,graph,database);
      try{
        if(phase.startsWith("reward-")) reward(phase,root,p,service,graph,sqlActivity);
        else switch(phase){
          case "legacy-read" -> {require(service.getInfluence(A)==17&&service.getInfluence(B)==10&&service.getInfluence(C)==5,"All old balances retained");require(service.findInfluenceOperation(OP).isEmpty(),"No invented old operation");}
          case "write" -> {
            require(service.getInfluence(A)==17,"Frozen legacy input");var receipt=service.addInfluenceOnce(request());
            require(receipt.changes().equals(Map.of(A,new Change(17,37),B,new Change(10,20),C,new Change(5,10))),"Exact complete original propagation");
            Files.writeString(root.resolve("receipt-time.txt"),Long.toString(receipt.timestamp()));service.addInfluence(A,-3,"later");
            when(graph.getFriends(any())).thenThrow(new IllegalStateException("Retry must not read changed graph"));require(service.addInfluenceOnce(request()).equals(receipt),"Exact retry");require(service.getInfluence(A)==34,"No duplicate reward");
          }
          case "read","read-after-old" -> {
            when(graph.getFriends(any())).thenThrow(new IllegalStateException("Retry must not read changed graph"));
            var receipt=service.findInfluenceOperation(OP).orElseThrow().requireRequest(request());
            require(receipt.timestamp()==Long.parseLong(Files.readString(root.resolve("receipt-time.txt"))),"Original timestamp");
            require(receipt.changes().equals(Map.of(A,new Change(17,37),B,new Change(10,20),C,new Change(5,10))),"Original batch preserved independently of later balances");
            require(service.addInfluenceOnce(request()).equals(receipt),"Retry after reopen");require(service.getInfluence(A)==(phase.equals("read")?34:33)&&service.getInfluence(B)==20&&service.getInfluence(C)==10,"Current balances unaffected");
          }
          case "conflict" -> {boolean failed=false;try{service.addInfluenceOnce(new Request(OP,B,20,request().source()));}catch(IllegalArgumentException expected){failed=true;}require(failed&&service.getInfluence(A)==34&&service.getInfluence(B)==20,"Conflict does not mutate");}
          case "stale" -> {var other=new SocialInfluenceServiceImpl(p,null,graph,database);try{other.addInfluence(A,-1,"external");boolean failed=false;try{service.addInfluenceOnce(new Request(UUID.randomUUID(),A,1,"stale"));}catch(IllegalStateException expected){failed=true;}require(failed,"Stale cached balance cannot overwrite");}finally{other.shutdown();}}
          default -> throw new IllegalArgumentException(phase);
        }
        legacyHistory(root);
      }finally{service.shutdown();}
    }
    System.out.println("{\"verified\":true,\"server_started\":false}");
  }
  static void reward(String phase,Path root,JavaPlugin p,SocialInfluenceServiceImpl service,RelationshipNetwork graph,boolean sqlActivity)throws Exception{
    var activities=new SocialActivityService();activities.initialize(p,sqlActivity?database(root.resolve("activity.db")):null);
    SocialInfluenceService provider=service;String id;
    if(phase.equals("reward-write")){
      id=activities.createParty(B,"Influence receipt","");activities.joinActivity(A,id);activities.startActivity(id);activities.endActivity(id);
      var c=activities.getActivityCompletion(id).orElseThrow();activities.prepareRewardClaim(new ActivityRewardClaim(UUID.randomUUID(),c.completionId(),id,A,Kind.PARTICIPATION,LocalDate.now(),false,1,0,Map.of(ActivityRewardType.INFLUENCE,new Part(20,"",Status.PREPARED))));
      Files.writeString(root.resolve("activity-id.txt"),id);var lost=mock(SocialInfluenceOperations.class);
      when(lost.addInfluenceOnce(any())).thenAnswer(inv->{service.addInfluenceOnce(inv.getArgument(0));throw new IllegalStateException("Lost acknowledgement after commit");});provider=lost;
    }else{id=Files.readString(root.resolve("activity-id.txt"));when(graph.getFriends(any())).thenThrow(new IllegalStateException("Graph must not be reapplied"));}
    try(var rewards=new ActivityRewardService(p,mock(ReputationService.class),provider,mock(EconomyService.class),mock(TitleService.class),activities)){
      if(phase.equals("reward-write")){
        boolean failed=false;try{rewards.grantParticipationReward(A,id).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);}catch(ExecutionException expected){failed=true;}require(failed,"Lost acknowledgement unresolved");
        require(activities.getRewardClaim(id,A,Kind.PARTICIPATION).orElseThrow().parts().get(ActivityRewardType.INFLUENCE).status()==Status.UNKNOWN,"Uncertainty retained");
      }else{
        var before=activities.getRewardClaim(id,A,Kind.PARTICIPATION).orElseThrow();
        require(before.parts().get(ActivityRewardType.INFLUENCE).status()==(phase.equals("reward-reconcile")?Status.UNKNOWN:Status.CONFIRMED),"Original activity state recovered");
        var receipt=rewards.getInfluenceDeliveryReceipt(id,A,Kind.PARTICIPATION).orElseThrow();require(receipt.changes().equals(Map.of(A,new Change(0,20),B,new Change(0,10),C,new Change(0,5))),"Actual complete durable provider evidence");
        require(before.equals(activities.getRewardClaim(id,A,Kind.PARTICIPATION).orElseThrow()),"Read does not reconcile");
        require(rewards.reconcileInfluenceReward(id,A,Kind.PARTICIPATION),"Exact receipt reconciles");rewards.grantParticipationReward(A,id).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
        require(activities.getRewardClaim(id,A,Kind.PARTICIPATION).orElseThrow().fullyConfirmed(),"Confirmed retained");
      }
      require(service.getInfluence(A)==20&&service.getInfluence(B)==10&&service.getInfluence(C)==5,"No second propagation");
    }finally{activities.close();}
  }
}
