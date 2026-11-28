package dev.starcore.starcore.social.simulation;

import static org.mockito.Mockito.*;

import dev.starcore.starcore.foundation.economy.EconomyService;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Kind;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Part;
import dev.starcore.starcore.social.simulation.ActivityRewardClaim.Status;
import dev.starcore.starcore.social.simulation.ActivityRewardService.ActivityRewardType;
import dev.starcore.starcore.social.simulation.ReputationService.ReputationChange;
import dev.starcore.starcore.social.simulation.ReputationService.ReputationReason;
import dev.starcore.starcore.title.TitleService;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;

/** Actual frozen provider and reward services, isolated folders and JVMs; no server is started. */
public class ReputationFileProbe {
  static final UUID PLAYER = new UUID(0, 1), HOST = new UUID(0, 2);
  static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
  static ReputationServiceImpl open(JavaPlugin plugin) {
    return new ReputationServiceImpl(plugin, null, Clock.fixed(Instant.ofEpochMilli(1000), ZoneOffset.UTC), 1000);
  }
  static void check(ReputationService service, int total, int size) {
    require(service.getReputation(PLAYER) == total, "Retained total: " + total);
    require(service.getHistoryEntries(PLAYER, 100).size() == size, "Complete retained history");
  }
  static void rejected(Runnable action) {
    boolean failed = false;
    try { action.run(); } catch (IllegalStateException | CompletionException expected) { failed = true; }
    require(failed, "Operation must fail closed");
  }
  public static void main(String[] args) throws Exception {
    String phase = args[0]; Path root = Path.of(args[1]); Files.createDirectories(root);
    JavaPlugin plugin = mock(JavaPlugin.class);
    when(plugin.getDataFolder()).thenReturn(root.toFile());
    when(plugin.getServer()).thenReturn(mock(Server.class));
    when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    Path checkpoint = root.resolve("social-simulation/reputation-state.yml");
    if (phase.equals("hold-lock")) {
      try (var channel = FileChannel.open(root.resolve("social-simulation/reputation-state.write.lock"), StandardOpenOption.WRITE);
          var lock = channel.lock()) {
        Files.writeString(root.resolve("lock-ready.txt"), "held");
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
        while (!Files.exists(root.resolve("lock-release.txt")) && System.nanoTime() < deadline) Thread.sleep(20);
        require(Files.exists(root.resolve("lock-release.txt")), "Lock holder released by verifier");
      }
    } else if (phase.equals("reject")) {
      rejected(() -> { var invalid = open(plugin); invalid.shutdown(); });
    } else if (phase.startsWith("reward-")) {
      reward(phase, root, plugin);
    } else {
      var service = open(plugin);
      try {
        switch (phase) {
          case "old-write", "old-ignores-new" -> {
            check(service, 0, 0);
            service.modifyReputation(PLAYER, 10, ReputationReason.HELP_PLAYER).join();
            check(service, 10, 1);
          }
          case "empty" -> { check(service, 0, 0); require(!Files.exists(checkpoint), "No invented legacy checkpoint"); }
          case "write" -> {
            check(service, 0, 0);
            service.modifyReputation(PLAYER, 10, ReputationReason.HELP_PLAYER).join();
            service.addAbility(PLAYER, 20, "ability: 世界\nretained").join();
            service.modifyReputation(PLAYER, Integer.MAX_VALUE, ReputationReason.HELP_PLAYER).join();
            service.modifyReputation(PLAYER, Integer.MAX_VALUE, ReputationReason.HELP_PLAYER).join();
            service.addWealth(PLAYER, 7, null).join();
            service.addCharisma(PLAYER, 3, "retained").join();
            check(service, 1030, 6);
          }
          case "read" -> {
            check(service, 1030, 6);
            var history = service.getHistoryEntries(PLAYER, 100);
            require(history.stream().map(ReputationChange::amount).toList().equals(List.of(3, 7, 0, 990, 20, 10)), "Actual capped deltas retained");
            require(history.getFirst().timestamp() == 1006 && history.getLast().timestamp() == 1001, "Monotonic time retained");
            require(history.get(1).description() == null && history.get(4).description().equals("ability: 世界\nretained"), "Descriptions retained");
          }
          case "append" -> {
            check(service, 1030, 6);
            service.modifyReputation(PLAYER, Integer.MIN_VALUE, ReputationReason.HELP_PLAYER).join();
            check(service, -970, 7);
          }
          case "read-appended" -> {
            check(service, -970, 7);
            require(service.getLastChange(PLAYER).amount() == -2000 && service.getLastChange(PLAYER).timestamp() == 1007, "Reopened delta and clock");
          }
          case "stale" -> {
            var other = open(plugin);
            try {
              service.addAbility(PLAYER, 1, "new-writer").join();
              byte[] bytes = Files.readAllBytes(checkpoint);
              rejected(() -> other.modifyReputation(PLAYER, 77, ReputationReason.HELP_PLAYER).join());
              rejected(() -> other.getProfile(PLAYER));
              require(Arrays.equals(bytes, Files.readAllBytes(checkpoint)), "Stale writer did not overwrite");
            } finally { other.shutdown(); }
          }
          case "read-stale" -> check(service, 1031, 7);
          case "write-failure" -> {
            byte[] bytes = Files.readAllBytes(checkpoint);
            Path temporary = checkpoint.resolveSibling("reputation-state.yml.tmp");
            Files.writeString(temporary, "injected interrupted write");
            rejected(() -> service.modifyReputation(PLAYER, 77, ReputationReason.HELP_PLAYER).join());
            rejected(() -> service.getProfile(PLAYER));
            require(Arrays.equals(bytes, Files.readAllBytes(checkpoint)), "Failed write retains original balance and history");
            Files.delete(temporary); // Only the obstruction created by this probe, in its disposable copy.
            rejected(() -> service.modifyReputation(PLAYER, 1, ReputationReason.HELP_PLAYER).join());
          }
          default -> throw new IllegalArgumentException(phase);
        }
      } finally { service.shutdown(); }
    }
    System.out.println("{\"phase\":\"" + phase + "\",\"verified\":true,\"server_started\":false}");
  }

  static void reward(String phase, Path root, JavaPlugin plugin) throws Exception {
    var reputation = open(plugin);
    var activities = new SocialActivityService(); activities.initialize(plugin, null);
    String id;
    if (phase.equals("reward-write")) {
      reputation.modifyReputation(PLAYER, 1000, ReputationReason.HELP_PLAYER).join();
      id = activities.createParty(HOST, "Persistent provider", "");
      activities.joinActivity(PLAYER, id); activities.startActivity(id); activities.endActivity(id);
      var completion = activities.getActivityCompletion(id).orElseThrow();
      activities.prepareRewardClaim(new ActivityRewardClaim(UUID.randomUUID(), completion.completionId(), id, PLAYER, Kind.PARTICIPATION,
          LocalDate.of(2026, 11, 29), false, 1, 0, Map.of(ActivityRewardType.REPUTATION, new Part(10, "", Status.PREPARED))));
      Files.writeString(root.resolve("activity-id.txt"), id);
    } else id = Files.readString(root.resolve("activity-id.txt"));
    var rewards = new ActivityRewardService(plugin, reputation, mock(SocialInfluenceService.class), mock(EconomyService.class), mock(TitleService.class), activities);
    try {
      var result = rewards.grantParticipationReward(PLAYER, id);
      require(result != null, "Real reward entry point accepted existing plan");
      result.deliveryCompletion().toCompletableFuture().get(5, TimeUnit.SECONDS);
      check(reputation, 1000, 2);
      require(reputation.getLastChange(PLAYER).amount() == 0, "Provider confirms successful capped change, not requested increase");
      var claim = activities.getRewardClaim(id, PLAYER, Kind.PARTICIPATION).orElseThrow();
      require(claim.parts().get(ActivityRewardType.REPUTATION).status() == Status.CONFIRMED, "Independent persistent reward receipt");
      require(claim.parts().get(ActivityRewardType.REPUTATION).amount() == 10, "Plan amount is distinct from applied amount");
    } finally { rewards.close(); activities.close(); reputation.shutdown(); }
  }
}
