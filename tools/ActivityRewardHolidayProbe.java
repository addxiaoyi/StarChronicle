package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.*;
import dev.starcore.starcore.social.simulation.ActivityRewardService.*;
import dev.starcore.starcore.social.simulation.ActivityRewardService.HolidayType;
import dev.starcore.starcore.title.TitleService;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Frozen actual services; acknowledged fake providers; no Minecraft runtime. */
public final class ActivityRewardHolidayProbe {
  static final UUID HOST=new UUID(0,1),GUEST=new UUID(0,2);
  static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
  static void configuration(Path folder,boolean active)throws Exception {
    var yaml=new StringBuilder("holidays:\n");var date=LocalDate.now();
    for(var holiday:HolidayType.values()) {
      yaml.append("  ").append(holiday.name().toLowerCase(Locale.ROOT)).append(":\n");
      if(active&&holiday==HolidayType.ANNIVERSARY) yaml.append("    enabled: true\n    month: ").append(date.getMonthValue()).append("\n    day: ").append(date.getDayOfMonth())
          .append("\n    multiplier: 2\n    bonus_rewards: ['MONEY:50']\n    title_reward: festival-title\n");
      else yaml.append("    enabled: false\n");
    }
    Files.writeString(folder.resolve("activity_rewards.yml"),yaml);
  }
  static String completed(SocialActivityService service) {
    String id=service.createParty(HOST,"Holiday party","");service.joinActivity(GUEST,id);service.startActivity(id);service.endActivity(id);return id;
  }
  public static void main(String[] args)throws Exception {
    String phase=args[0],mode=args[1];Path folder=Path.of(args[2]);Files.createDirectories(folder);
    if(phase.equals("old-write"))configuration(folder,false);
    if(phase.equals("write"))configuration(folder,true);
    var plugin=mock(JavaPlugin.class);when(plugin.getDataFolder()).thenReturn(folder.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class));when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    DatabaseService database=null;
    if(mode.equals("sqlite")) {
      var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
      database=mock(DatabaseService.class);when(database.isRunning()).thenReturn(true);
      when(database.dataSource()).thenReturn(Optional.of(source));when(database.getConnection()).thenAnswer(inv->source.getConnection());
    }
    var activities=new SocialActivityService();
    if(phase.equals("reject")) {
      boolean rejected=false;try{activities.initialize(plugin,database);}catch(IllegalStateException expected){rejected=true;}
      require(rejected&&activities.isRecoveryRequired(),"Unsupported/malformed holiday ledger must reject");
    } else {
      activities.initialize(plugin,database);
      var reputation=mock(ReputationService.class);var influence=mock(SocialInfluenceService.class);var economy=mock(EconomyService.class);var titles=mock(TitleService.class);
      when(reputation.modifyReputation(any(),anyInt(),any())).thenReturn(CompletableFuture.completedFuture(true));
      when(economy.deposit(any(),any())).thenReturn(true);when(titles.unlockTitle(any(),any())).thenReturn(CompletableFuture.completedFuture(true));
      try(var rewards=new ActivityRewardService(plugin,reputation,influence,economy,titles,activities)) {
        if(phase.equals("old-write")) {
          String old=completed(activities),next=completed(activities);
          rewards.grantHostReward(HOST,old,2).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
          var claim=activities.getRewardClaim(old,HOST,Kind.HOST).orElseThrow();require(claim.fullyConfirmed(),"Old providers confirmed");
          Files.writeString(folder.resolve("old-activity.txt"),old);Files.writeString(folder.resolve("activity.txt"),next);
          Files.writeString(folder.resolve("old-claim.txt"),claim.operationId().toString());
        } else {
          String old=Files.readString(folder.resolve("old-activity.txt")),id=Files.readString(folder.resolve("activity.txt"));
          rewards.grantHostReward(HOST,old,2).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
          var oldClaim=activities.getRewardClaim(old,HOST,Kind.HOST).orElseThrow();
          require(oldClaim.operationId().toString().equals(Files.readString(folder.resolve("old-claim.txt")))&&oldClaim.parts().get(ActivityRewardType.MONEY).amount()==100,"Old plan preserved without new retroactive bonus");
          verifyNoInteractions(reputation,influence,economy,titles);
          if(phase.equals("write"))rewards.setGlobalMultiplier(2);
          rewards.grantHostReward(HOST,id,2).deliveryCompletion().toCompletableFuture().get(5,TimeUnit.SECONDS);
          var claim=activities.getRewardClaim(id,HOST,Kind.HOST).orElseThrow();
          require(claim.fullyConfirmed()&&claim.parts().get(ActivityRewardType.MONEY).amount()==500,"Numeric holiday bonus persisted");
          require(claim.parts().get(ActivityRewardType.TITLE).detail().equals("主持人_聚会")&&claim.parts().get(ActivityRewardType.HOLIDAY_TITLE).detail().equals("festival-title"),"Independent titles preserved");
          if(phase.equals("write")) {
            verify(economy).deposit(HOST,java.math.BigDecimal.valueOf(500));verify(titles).unlockTitle(HOST,"主持人_聚会");verify(titles).unlockTitle(HOST,"festival-title");
            Files.writeString(folder.resolve("claim.txt"),claim.operationId().toString());
          } else {
            require(phase.equals("read")&&claim.operationId().toString().equals(Files.readString(folder.resolve("claim.txt"))),"Original holiday operation recovered");
            verifyNoInteractions(reputation,influence,economy,titles);
          }
        }
      }
    }
    activities.close();System.out.println("{\"verified\":true,\"phase\":\""+phase+"\",\"server_started\":false}");
  }
}
