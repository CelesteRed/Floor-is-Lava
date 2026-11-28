package com.lavarising.v2;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * State of the in-round "speed up the lava" vote. Pure logic (no Bukkit calls) so it can be tested offline; GameManager
 * owns the timing, messages and the actual lava speed.
 */
final class LavaSpeedVote {
   enum Result {
      NOT_OPEN,
      ALREADY_VOTED,
      COUNTED,
      PASSED
   }

   private final Set<UUID> yes = new HashSet<>();
   private boolean open;
   private int speedups;

   static int votesNeeded(int online, int percent) {
      return Math.max(1, (int)Math.ceil(online * Math.max(1, Math.min(100, percent)) / 100.0));
   }

   boolean isOpen() {
      return this.open;
   }

   int speedups() {
      return this.speedups;
   }

   void open() {
      this.yes.clear();
      this.open = true;
   }

   void close() {
      this.yes.clear();
      this.open = false;
   }

   void reset() {
      this.close();
      this.speedups = 0;
   }

   /** Yes votes from players who are still online. */
   int yesCount(Collection<UUID> online) {
      int count = 0;

      for (UUID id : online) {
         if (this.yes.contains(id)) {
            count++;
         }
      }

      return count;
   }

   boolean passes(Collection<UUID> online, int percent) {
      return this.open && !online.isEmpty() && this.yesCount(online) >= votesNeeded(online.size(), percent);
   }

   Result vote(UUID voter, Collection<UUID> online, int percent) {
      if (!this.open) {
         return LavaSpeedVote.Result.NOT_OPEN;
      } else if (!this.yes.add(voter)) {
         return LavaSpeedVote.Result.ALREADY_VOTED;
      } else {
         return this.passes(online, percent) ? LavaSpeedVote.Result.PASSED : LavaSpeedVote.Result.COUNTED;
      }
   }

   /** Records a successful vote: closes it and counts the speed-up. */
   void passed() {
      this.close();
      this.speedups++;
   }
}
