package com.lavarising.v2;

import java.util.Set;
import java.util.UUID;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public final class LavaRoundStartedEvent extends Event {
   private static final HandlerList HANDLERS = new HandlerList();
   private final UUID roundId;
   private final Set<UUID> participantIds;

   public LavaRoundStartedEvent(UUID roundId, Set<UUID> participantIds) {
      this.roundId = roundId;
      this.participantIds = Set.copyOf(participantIds);
   }

   public UUID roundId() {
      return this.roundId;
   }

   public Set<UUID> participantIds() {
      return this.participantIds;
   }

   public static HandlerList getHandlerList() {
      return HANDLERS;
   }

   public HandlerList getHandlers() {
      return HANDLERS;
   }
}
