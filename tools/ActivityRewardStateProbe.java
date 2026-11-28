package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardService.*;
import dev.starcore.starcore.social.simulation.SocialActivityService.SocialActivityType;
import dev.starcore.starcore.title.TitleService;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;

/** Runs real frozen legacy/new reward data services; no server or real economic provider. */
public final class ActivityRewardStateProbe {
  static final UUID PLAYER=new UUID(0,1);
  static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
  @SuppressWarnings("unchecked") static <K,V> Map<K,V> field(ActivityRewardService rewards,String name)throws Exception{
    Field field=ActivityRewardService.class.getDeclaredField(name);field.setAccessible(true);return (Map<K,V>)field.get(rewards);
  }
  public static void main(String[] args)throws Exception {
    String phase=args[0];Path folder=Path.of(args[1]);Files.createDirectories(folder);
    var plugin=mock(JavaPlugin.class);when(plugin.getDataFolder()).thenReturn(folder.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class));when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    var reputation=mock(ReputationService.class);var influence=mock(SocialInfluenceService.class);
    var economy=mock(EconomyService.class);var titles=mock(TitleService.class);var activities=new SocialActivityService();
    try(var rewards=new ActivityRewardService(plugin,reputation,influence,economy,titles,activities)) {
      if(phase.equals("old-write")) {
        ActivityRewardStateProbe.<UUID,Map<SocialActivityType,Integer>>field(rewards,"participationStreaks").put(PLAYER,Map.of(SocialActivityType.PARTY,6));
        ActivityRewardStateProbe.<UUID,Map<SocialActivityType,LocalDate>>field(rewards,"streakLastDates").put(PLAYER,Map.of(SocialActivityType.PARTY,LocalDate.now().minusDays(1)));
        ActivityRewardStateProbe.<UUID,Set<String>>field(rewards,"todayParticipations").put(PLAYER,Set.of("old-party"));
        ActivityRewardStateProbe.<UUID,List<RewardHistoryEntry>>field(rewards,"rewardHistory").put(PLAYER,List.of(new RewardHistoryEntry("old-party",SocialActivityType.PARTY,ActivityRewardType.MONEY,123,LocalDate.of(2026,1,3),true,6,null)));
        rewards.setGlobalMultiplier(2);rewards.saveParticipationData();
      } else if(phase.equals("old-rewrite")) {
        rewards.loadParticipationData();require(rewards.getGlobalMultiplier()==2,"Old binary sees original legacy multiplier, not migrated value");
        rewards.saveParticipationData();
      } else if(phase.equals("reject")) {
        boolean refused=false;try{rewards.loadParticipationData();}catch(IllegalStateException expected){refused=true;}
        require(refused,"Whole recovery must reject");refused=false;
        try{rewards.saveParticipationData();}catch(IllegalStateException expected){refused=true;}
        require(refused,"Failed recovery cannot overwrite evidence");
      } else {
        rewards.loadStreaks();require(rewards.getRewardHistory(PLAYER).size()==1,"Partial legacy API loads complete history");
        require(rewards.getRewardSummary(PLAYER).get(ActivityRewardType.MONEY)==123,"Original requested amount preserved");
        if(phase.equals("write")) {
          require(rewards.getGlobalMultiplier()==2,"Original multiplier loaded");
          rewards.saveStreaks();rewards.setGlobalMultiplier(3);rewards.saveRewardHistory();
          Files.writeString(folder.resolve("multiplier.txt"),"3");
        } else if(phase.equals("stale")) {
          try(var other=new ActivityRewardService(plugin,reputation,influence,economy,titles,activities)) {
            other.loadParticipationData();rewards.setGlobalMultiplier(4);
            boolean refused=false;try{other.setGlobalMultiplier(5);}catch(IllegalStateException expected){refused=true;}
            require(refused,"Stale writer rejected");Files.writeString(folder.resolve("multiplier.txt"),"4");
          }
        } else if(!phase.equals("read")) throw new IllegalArgumentException(phase);
        require(rewards.getGlobalMultiplier()==Double.parseDouble(Files.readString(folder.resolve("multiplier.txt"))),"Committed multiplier recovered");
        require(rewards.getRewardHistory(PLAYER).getFirst().timestamp().equals(LocalDate.of(2026,1,3)),"Legacy timestamp preserved");
        require(activities.getRewardClaims(PLAYER,"",100).isEmpty(),"Legacy history never becomes confirmed delivery");
      }
      verifyNoInteractions(reputation,influence,economy,titles);
    } finally {activities.close();}
    System.out.println("{\"verified\":true,\"phase\":\""+phase+"\",\"server_started\":false}");
  }
}
