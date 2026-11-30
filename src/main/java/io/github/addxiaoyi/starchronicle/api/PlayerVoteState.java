package io.github.addxiaoyi.starchronicle.api;

import java.util.Objects;

/** Caller-scoped personal ballot state for one active story node. */
public record PlayerVoteState(String instanceId,String nodeId,String choiceId,long revision,boolean canWithdraw) {
    public PlayerVoteState {
        Objects.requireNonNull(instanceId);Objects.requireNonNull(nodeId);
        if(revision<0)throw new IllegalArgumentException("Ballot revision cannot be negative");
        if(canWithdraw&&(choiceId==null||revision==0))throw new IllegalArgumentException("A withdrawable ballot requires a choice and revision");
    }
}
