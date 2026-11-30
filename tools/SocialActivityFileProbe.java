package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;
import dev.starcore.starcore.social.simulation.SocialActivityService.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;

/** Runs the packaged file service in independent JVMs without a Minecraft server. */
public final class SocialActivityFileProbe {
  static final UUID HOST=new UUID(0,1),GUEST=new UUID(0,2),APPLICANT=new UUID(0,3);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  public static void main(String[] args)throws Exception {
    String phase=args[0];Path root=Path.of(args[1]);Files.createDirectories(root);
    JavaPlugin plugin=mock(JavaPlugin.class);
    when(plugin.getDataFolder()).thenReturn(root.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class));
    when(plugin.getLogger()).thenReturn(Logger.getLogger("activity-file-offline"));
    var service=new SocialActivityService();
    if(phase.equals("reject")) {
      boolean failed=false;
      try{service.initialize(plugin,null);}catch(IllegalStateException expected){failed=true;}
      require(failed&&service.isRecoveryRequired()&&service.getAllActivities().isEmpty(),"Damaged file rejected before publication");
      service.close();
    } else {
      service.initialize(plugin,null);
      switch(phase) {
        case "old-write" -> {
          String id=service.createParty(HOST,"old-memory","");
          service.inviteToActivity(HOST,GUEST,id);
          Files.writeString(root.resolve("old-id.txt"),id);
          service.close();
          require(!Files.exists(root.resolve("social-simulation/activity-state.json")),"Old file mode never wrote activity state");
        }
        case "new-write" -> {
          require(service.getAllActivities().isEmpty(),"Absent historical memory not reconstructed");
          String id=service.createCompetitionAsync(HOST,"quiz","description",CompetitionType.QUIZ).get(10,TimeUnit.SECONDS);
          service.inviteToActivity(HOST,GUEST,id);
          require(service.joinActivityAsync(GUEST,id).get(10,TimeUnit.SECONDS),"Async join committed");
          require(service.startActivity(id),"Activity started");
          Files.writeString(root.resolve("id.txt"),id);
          Files.writeString(root.resolve("started.txt"),Long.toString(service.getActivity(id).orElseThrow().startTime()));
          service.close();
          var store=new SocialActivityStateFile(root.resolve("social-simulation/activity-state.json"));
          SocialActivity a=store.load().get(id);
          require(store.save(new SocialActivity(a.id(),a.name(),a.description(),a.type(),a.host(),a.startTime(),a.duration(),
              a.participants(),Set.of(APPLICANT),a.invited(),a.status(),a.maxParticipants(),a.metadata())),"Pending application stored");
        }
        case "read" -> {
          String id=Files.readString(root.resolve("id.txt"));SocialActivity a=service.getActivity(id).orElseThrow();
          require(a.startTime()==Long.parseLong(Files.readString(root.resolve("started.txt"))),"Original time retained");
          require(a.status()==ActivityStatus.ACTIVE&&a.type()==SocialActivityType.COMPETITION,"Type/status recovered");
          require(a.participants().equals(Set.of(HOST,GUEST))&&a.applicants().equals(Set.of(APPLICANT))&&a.invited().equals(Set.of(GUEST)),"All memberships recovered");
          require(a.maxParticipants()==50&&a.metadata().get("type").equals("QUIZ"),"Competition settings retained");
          require(service.hasRecordedAuxiliaryHistory(id),"New file has complete auxiliary provenance");
        }
        case "cancel" -> service.cancelActivity(Files.readString(root.resolve("id.txt")));
        case "terminal" -> {
          String id=Files.readString(root.resolve("id.txt"));
          require(service.getAllActivities().isEmpty()&&service.getPlayerActivities(HOST).isEmpty(),"Terminal activity is not live");
          require(service.hasRecordedAuxiliaryHistory(id),"Terminal evidence retained");
        }
        default -> throw new IllegalArgumentException(phase);
      }
      service.close();
    }
    System.out.println("{\"verified\":true,\"phase\":\""+phase+"\",\"server_started\":false}");
  }
}
