package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.DatabaseService;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.sqlite.SQLiteDataSource;

/** Legacy reward SQL fixture is evidence only; no payout provider or Minecraft is started. */
public final class LegacyActivityRewardProbe {
  static final UUID HOST=UUID.fromString("abcdefab-cdef-abcd-efab-cdefabcdefab"),GUEST=new UUID(0,2);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  static SocialActivityService open(DatabaseService database){var service=new SocialActivityService();service.initialize(null,database);return service;}
  public static void main(String[] args)throws Exception {
    String phase=args[0];Path folder=Path.of(args[1]);Files.createDirectories(folder);
    var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+folder.resolve("activities.db"));
    var database=mock(DatabaseService.class);when(database.isRunning()).thenReturn(true);
    when(database.dataSource()).thenReturn(Optional.of(source));when(database.getConnection()).thenAnswer(inv->source.getConnection());
    if(phase.equals("reject")) {
      var failed=new SocialActivityService();boolean rejected=false;
      try{failed.initialize(null,database);}catch(IllegalStateException expected){rejected=true;}
      require(rejected&&failed.isRecoveryRequired()&&failed.getAllActivities().isEmpty(),"Damaged legacy evidence rejects complete recovery");
      failed.close();
    } else {
      var service=open(database);
      switch(phase) {
        case "old-write" -> {String id=service.createParty(HOST,"legacy","");Files.writeString(folder.resolve("id.txt"),id);}
        case "read" -> {
          require(service.hasLegacyRewardTable(),"Legacy reward table observed");
          var first=service.getLegacyRewardEvidence(HOST,0,100);var second=service.getLegacyRewardEvidence(HOST,first.getLast().id(),100);
          require(first.size()==100&&second.size()==30,"Exact stable-id pagination over all rows");
          require(first.getFirst().originalPlayerUuid().equals(HOST.toString().toUpperCase(Locale.ROOT)),"Original player spelling retained");
          require(first.getFirst().earnedAt()==12345&&second.getLast().earnedAt()==12345,"Equal old timestamps retained");
          require(first.stream().allMatch(row->row.deliveryEvidence().equals("LEGACY_UNVERIFIED")),"No claimed flag promoted to delivery");
          require(first.get(0).claimedFlag()==0&&first.get(1).claimedFlag()==1&&first.get(2).claimedFlag()==null,"All three flag states retained");
          require(service.getPendingReward(HOST)==null&&!service.claimReward(HOST),"Legacy evidence is not payable");
        }
        case "mutate" -> {
          String id=Files.readString(folder.resolve("id.txt"));
          require(service.joinActivity(GUEST,id)&&service.startActivity(id),"Actual activity writes succeeded");
          service.cancelActivity(id);require(service.getActivity(id).isEmpty(),"Cancelled activity retired");
        }
        case "stale" -> {
          try(var c=source.getConnection();var s=c.createStatement()){s.executeUpdate("UPDATE activity_rewards SET reputation_amount=99 WHERE id=1");}
          boolean rejected=false;try{service.createParty(HOST,"stale","");}catch(IllegalStateException expected){rejected=true;}
          require(rejected&&service.isRecoveryRequired(),"Stale activity writer rejects externally changed reward evidence");
        }
        default -> throw new IllegalArgumentException(phase);
      }
      service.close();
    }
    System.out.println("{\"verified\":true,\"phase\":\""+phase+"\",\"server_started\":false}");
  }
}
