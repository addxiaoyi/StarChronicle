package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;

import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Kind;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Part;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Status;
import dev.starcore.starcore.social.simulation.ActivityRewardService.ActivityRewardType;
import dev.starcore.starcore.title.TitleService;
import io.papermc.paper.threadedregions.scheduler.AsyncScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;

/** Frozen influence providers, propagation, decay and actual reward receipts without a server. */
public class InfluenceFileProbe {
  static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);
  static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
  static void rejected(Runnable action) {
    boolean failed = false; try { action.run(); } catch (IllegalStateException expected) { failed = true; }
    require(failed, "Operation must fail closed");
  }
  static void values(SocialInfluenceService service, int a, int b, int c) {
    require(service.getInfluence(A) == a && service.getInfluence(B) == b && service.getInfluence(C) == c, "All committed influence balances");
  }
  static SocialInfluenceServiceImpl open(JavaPlugin plugin, RelationshipNetwork network) {
    return new SocialInfluenceServiceImpl(plugin, null, network, null);
  }
  static List<?> history(Path file) throws Exception {
    Map<?, ?> root = new org.yaml.snakeyaml.Yaml().load(Files.readString(file)); return (List<?>) root.get("history");
  }
  public static void main(String[] args) throws Exception {
    String phase = args[0]; Path root = Path.of(args[1]); Files.createDirectories(root);
    JavaPlugin plugin = mock(JavaPlugin.class); Server server = mock(Server.class);
    when(plugin.getDataFolder()).thenReturn(root.toFile()); when(plugin.getServer()).thenReturn(server);
    when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger()); when(plugin.isEnabled()).thenReturn(true);
    RelationshipNetwork network = mock(RelationshipNetwork.class);
    when(network.getFriends(A)).thenReturn(Set.of(B)); when(network.getFriends(B)).thenReturn(Set.of(C)); when(network.getFriends(C)).thenReturn(Set.of());
    AsyncScheduler scheduler = mock(AsyncScheduler.class); when(server.getAsyncScheduler()).thenReturn(scheduler);
    var callback = new AtomicReference<Consumer<ScheduledTask>>();
    when(scheduler.runAtFixedRate(eq(plugin), any(), anyLong(), anyLong(), any())).thenAnswer(inv -> {
      callback.set(inv.getArgument(1)); return mock(ScheduledTask.class);
    });
    Path file = root.resolve("social-simulation/influence-state.yml");
    if (phase.equals("hold-lock")) {
      try (var channel = FileChannel.open(root.resolve("social-simulation/influence-state.write.lock"), StandardOpenOption.WRITE); var lock = channel.lock()) {
        Files.writeString(root.resolve("lock-ready.txt"), "held"); long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
        while (!Files.exists(root.resolve("lock-release.txt")) && System.nanoTime() < deadline) Thread.sleep(20);
        require(Files.exists(root.resolve("lock-release.txt")), "Verifier released holder");
      }
    } else if (phase.equals("reject")) rejected(() -> { var invalid = open(plugin, network); invalid.shutdown(); });
    else if (phase.startsWith("reward-")) reward(phase, root, plugin, network);
    else {
      var service = open(plugin, network);
      try {
        switch (phase) {
          case "old-write", "old-ignores-new" -> { values(service, 0, 0, 0); service.addInfluence(A, 20, "legacy"); values(service, 20, 10, 5); }
          case "empty" -> { values(service, 0, 0, 0); require(!Files.exists(file), "No invented legacy state"); }
          case "write" -> {
            values(service, 0, 0, 0); service.addInfluence(A, 20, "source: 世界\ncontrol\u0001"); service.addInfluence(A, 10, null); values(service, 30, 15, 7);
          }
          case "read" -> {
            values(service, 30, 15, 7); require(history(file).size() == 2, "Both full source batches retained");
            require(((Map<?, ?>) history(file).getFirst()).get("source").equals("source: 世界\ncontrol\u0001"), "Control/unicode source retained");
            require(((Map<?, ?>) history(file).getLast()).get("source") == null, "Nullable source retained");
          }
          case "append" -> { values(service, 30, 15, 7); service.addInfluence(A, -50, "clamped"); values(service, 0, 15, 7); }
          case "read-appended" -> { values(service, 0, 15, 7); require(history(file).size() == 3, "Complete history after append"); }
          case "decay" -> { service.startDecayTask(); callback.get().accept(null); values(service, 29, 14, 6); }
          case "read-decayed" -> {
            values(service, 29, 14, 6); require(history(file).size() == 3, "Decay evidence retained without replay");
            Map<?, ?> batch = (Map<?, ?>) history(file).getLast(); require(batch.get("kind").equals("DECAY"), "Decay kind retained");
            Map<?, ?> document = new org.yaml.snakeyaml.Yaml().load(Files.readString(file));
            for (Object row : ((Map<?, ?>) document.get("profiles")).values()) require(((Map<?, ?>) row).get("last-decay").equals(batch.get("timestamp")), "All decay timestamps share the batch commit");
          }
          case "stale" -> {
            var stale = open(plugin, network);
            try {
              service.addInfluence(A, 10, "winner"); byte[] bytes = Files.readAllBytes(file);
              rejected(() -> stale.addInfluence(A, 20, "stale")); rejected(() -> stale.getInfluence(B));
              require(Arrays.equals(bytes, Files.readAllBytes(file)), "No stale overwrite");
            } finally { stale.shutdown(); }
          }
          case "read-stale" -> values(service, 40, 20, 9);
          case "write-failure" -> {
            byte[] bytes = Files.readAllBytes(file); Path obstruction = file.resolveSibling("influence-state.yml.tmp"); Files.writeString(obstruction, "injected");
            rejected(() -> service.addInfluence(A, 20, "failed")); rejected(() -> service.getInfluence(C));
            require(Arrays.equals(bytes, Files.readAllBytes(file)), "No partial propagation or source commit"); Files.delete(obstruction);
            rejected(() -> service.addInfluence(A, 1, "still isolated"));
          }
          default -> throw new IllegalArgumentException(phase);
        }
      } finally { service.shutdown(); }
    }
    System.out.println("{\"phase\":\""+phase+"\",\"verified\":true,\"server_started\":false}");
  }
  static void reward(String phase, Path root, JavaPlugin plugin, RelationshipNetwork network) throws Exception {
    var influence = open(plugin, network); var activities = new SocialActivityService(); activities.initialize(plugin, null);
    String id;
    if (phase.equals("reward-write")) {
      id = activities.createParty(B, "Influence", ""); activities.joinActivity(A, id); activities.startActivity(id); activities.endActivity(id);
      var completion = activities.getActivityCompletion(id).orElseThrow();
      activities.prepareRewardClaim(new ActivityRewardClaim(UUID.randomUUID(), completion.completionId(), id, A, Kind.PARTICIPATION,
          LocalDate.now(), false, 1, 0, Map.of(ActivityRewardType.INFLUENCE, new Part(20, "", Status.PREPARED))));
      Files.writeString(root.resolve("activity-id.txt"), id);
    } else id = Files.readString(root.resolve("activity-id.txt"));
    var rewards = new ActivityRewardService(plugin, mock(ReputationService.class), influence, mock(EconomyService.class), mock(TitleService.class), activities);
    try {
      var result = rewards.grantParticipationReward(A, id); require(result != null, "Actual reward entry point accepted");
      result.deliveryCompletion().toCompletableFuture().get(5, TimeUnit.SECONDS); values(influence, 20, 10, 5);
      require(history(root.resolve("social-simulation/influence-state.yml")).size() == 1, "Confirmed provider not replayed");
      var claim = activities.getRewardClaim(id, A, Kind.PARTICIPATION).orElseThrow();
      require(claim.parts().get(ActivityRewardType.INFLUENCE).status() == Status.CONFIRMED, "Persistent influence confirmation");
    } finally { rewards.close(); activities.close(); influence.shutdown(); }
  }
}
