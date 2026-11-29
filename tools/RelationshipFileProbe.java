package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;

import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Kind;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Part;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Status;
import dev.starcore.starcore.social.simulation.ActivityRewardService.ActivityRewardType;
import dev.starcore.starcore.social.simulation.RelationshipNetwork.RelationshipType;
import dev.starcore.starcore.title.TitleService;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;

/** Frozen relationship history and real graph/influence/reward integration, without a server. */
public class RelationshipFileProbe {
  static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);
  static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
  static void rejected(Runnable action) { boolean rejected = false; try { action.run(); } catch (IllegalStateException expected) { rejected = true; } require(rejected, "Operation fails closed"); }
  static RelationshipNetworkImpl open(JavaPlugin plugin) { return new RelationshipNetworkImpl(plugin, null, Clock.fixed(Instant.ofEpochMilli(1000), ZoneOffset.UTC)); }
  static void relation(RelationshipNetwork service, int strength, int count) {
    var value = service.getRelationship(B, A); require(value.strength() == strength && value.history().size() == count, "Committed relationship and history");
  }
  public static void main(String[] args) throws Exception {
    String phase = args[0]; Path root = Path.of(args[1]); Files.createDirectories(root);
    JavaPlugin plugin = mock(JavaPlugin.class); when(plugin.getDataFolder()).thenReturn(root.toFile()); when(plugin.getServer()).thenReturn(mock(Server.class));
    when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    Path file = root.resolve("social-simulation/relationship-state.yml");
    if (phase.equals("hold-lock")) {
      try (var channel = FileChannel.open(root.resolve("social-simulation/relationship-state.write.lock"), StandardOpenOption.WRITE); var lock = channel.lock()) {
        Files.writeString(root.resolve("lock-ready.txt"), "held"); long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
        while (!Files.exists(root.resolve("lock-release.txt")) && System.nanoTime() < deadline) Thread.sleep(20);
        require(Files.exists(root.resolve("lock-release.txt")), "Verifier released holder");
      }
    } else if (phase.equals("reject")) rejected(() -> { var invalid = open(plugin); invalid.shutdown(); });
    else if (phase.startsWith("reward-")) reward(phase, root, plugin);
    else {
      var service = open(plugin);
      try {
        switch (phase) {
          case "old-write", "old-ignores-new" -> { relation(service, 0, 0); service.setRelationship(B, A, RelationshipType.LOVER, 50); relation(service, 50, 1); }
          case "empty" -> { relation(service, 0, 0); require(!Files.exists(file), "No invented legacy relationships"); }
          case "write" -> {
            service.setRelationship(B, A, RelationshipType.LOVER, 50); service.increaseStrength(A, B, Integer.MAX_VALUE);
            service.decreaseStrength(B, A, Integer.MIN_VALUE); service.applyDecay(100); service.setRelationship(B, C, RelationshipType.ENEMY, -50); relation(service, 90, 4);
          }
          case "read" -> {
            relation(service, 90, 4); var value = service.getRelationship(A, B);
            require(value.player1().equals(A) && value.player2().equals(B) && value.createdAt() == 1000 && value.lastInteraction() == 1002, "Pair and times retained");
            require(value.history().stream().map(RelationshipNetwork.Interaction::strengthChange).toList().equals(List.of(-10, 0, 50, 50)), "Applied clamped changes retained");
            require(value.history().get(1).description().equals("关系下降"), "Original Unicode description retained");
            require(service.getFriends(A).equals(Set.of(B)) && service.getEnemies(B).equals(Set.of(C)), "Graph indexes rebuilt from authority");
          }
          case "append" -> { service.removeRelationship(A, B); service.removeRelationship(B, A); Files.writeString(root.resolve("expected-backup.sha256"), HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)))); service.setRelationship(A, B, RelationshipType.ENEMY, -50); relation(service, -50, 6); }
          case "read-appended" -> {
            relation(service, -50, 6); var value = service.getRelationship(A, B);
            require(value.createdAt() == 1005 && value.lastInteraction() == 1005, "Recreation advances beyond retained removal");
            require(value.history().get(1).action().equals("REMOVE"), "Removal retained after recreation");
          }
          case "decay" -> { service.applyDecay(100); relation(service, 81, 5); }
          case "read-decayed" -> { relation(service, 81, 5); require(service.getRelationship(A, B).lastInteraction() == 1002, "Decay preserves last actual interaction"); require(service.getRelationship(B, C).strength() == -50, "Negative relationship not decayed"); }
          case "stale" -> {
            var stale = open(plugin);
            try { service.increaseStrength(A, B, 5); byte[] bytes = Files.readAllBytes(file); rejected(() -> stale.removeRelationship(A, B)); rejected(() -> stale.getFriends(A)); require(Arrays.equals(bytes, Files.readAllBytes(file)), "No stale overwrite"); }
            finally { stale.shutdown(); }
          }
          case "read-stale" -> relation(service, 95, 5);
          case "write-failure" -> {
            byte[] bytes = Files.readAllBytes(file); Path obstruction = file.resolveSibling("relationship-state.yml.tmp"); Files.writeString(obstruction, "injected");
            rejected(() -> service.removeRelationship(A, B)); rejected(() -> service.getFriends(A)); require(Arrays.equals(bytes, Files.readAllBytes(file)), "No partial removal or history");
            Files.delete(obstruction); rejected(() -> service.increaseStrength(A, B, 1));
          }
          default -> throw new IllegalArgumentException(phase);
        }
      } finally { service.shutdown(); }
    }
    System.out.println("{\"phase\":\""+phase+"\",\"verified\":true,\"server_started\":false}");
  }
  static void reward(String phase, Path root, JavaPlugin plugin) throws Exception {
    var graph = open(plugin);
    if (phase.equals("reward-write")) { graph.setRelationship(A, B, RelationshipType.FRIEND, 50); graph.setRelationship(B, C, RelationshipType.FRIEND, 50); }
    var influence = new SocialInfluenceServiceImpl(plugin, null, graph, null); var activities = new SocialActivityService(); activities.initialize(plugin, null); String id;
    if (phase.equals("reward-write")) {
      id = activities.createParty(B, "Persistent friends", ""); activities.joinActivity(A, id); activities.startActivity(id); activities.endActivity(id);
      var completion = activities.getActivityCompletion(id).orElseThrow(); activities.prepareRewardClaim(new ActivityRewardClaim(UUID.randomUUID(), completion.completionId(), id, A, Kind.PARTICIPATION,
          LocalDate.now(), false, 1, 0, Map.of(ActivityRewardType.INFLUENCE, new Part(20, "", Status.PREPARED)))); Files.writeString(root.resolve("activity-id.txt"), id);
    } else id = Files.readString(root.resolve("activity-id.txt"));
    var rewards = new ActivityRewardService(plugin, mock(ReputationService.class), influence, mock(EconomyService.class), mock(TitleService.class), activities);
    try {
      var result = rewards.grantParticipationReward(A, id); require(result != null, "Actual reward entry accepted"); result.deliveryCompletion().toCompletableFuture().get(5, TimeUnit.SECONDS);
      require(graph.getFriends(A).equals(Set.of(B)) && graph.getFriends(B).equals(Set.of(A, C)), "Real symmetric graph recovered");
      require(influence.getInfluence(A) == 20 && influence.getInfluence(B) == 10 && influence.getInfluence(C) == 2, "Real graph propagation retained without replay");
      require(activities.getRewardClaim(id, A, Kind.PARTICIPATION).orElseThrow().parts().get(ActivityRewardType.INFLUENCE).status() == Status.CONFIRMED, "Persistent reward receipt");
    } finally { rewards.close(); activities.close(); influence.shutdown(); graph.shutdown(); }
  }
}
