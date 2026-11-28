package com.lavarising.v2;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Lava speed vote: 80% of online players, one vote each, offline votes don't count, resets per round. */
public final class LavaSpeedVoteTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static List<UUID> players(int n) {
      List<UUID> list = new ArrayList<>();
      for (int i = 0; i < n; i++) list.add(UUID.randomUUID());
      return list;
   }

   public static void main(String[] args) {
      check(LavaSpeedVote.votesNeeded(10, 80) == 8, "10 players need 8");
      check(LavaSpeedVote.votesNeeded(4, 80) == 4, "4 players need 4 (3.2 rounds up)");
      check(LavaSpeedVote.votesNeeded(5, 80) == 4, "5 players need 4");
      check(LavaSpeedVote.votesNeeded(1, 80) == 1, "1 player needs 1");
      check(LavaSpeedVote.votesNeeded(0, 80) == 1, "never 0 needed");
      System.out.println("PASS: 80% rounds up (10 -> 8, 5 -> 4, 4 -> 4, 1 -> 1)");

      LavaSpeedVote vote = new LavaSpeedVote();
      List<UUID> online = players(5);
      check(vote.vote(online.get(0), online, 80) == LavaSpeedVote.Result.NOT_OPEN, "Voting before the vote opened");
      vote.open();
      check(vote.vote(online.get(0), online, 80) == LavaSpeedVote.Result.COUNTED, "First vote not counted");
      check(vote.vote(online.get(0), online, 80) == LavaSpeedVote.Result.ALREADY_VOTED, "Double vote counted");
      check(vote.vote(online.get(1), online, 80) == LavaSpeedVote.Result.COUNTED, "2/4");
      check(vote.vote(online.get(2), online, 80) == LavaSpeedVote.Result.COUNTED, "3/4");
      check(vote.vote(online.get(3), online, 80) == LavaSpeedVote.Result.PASSED, "4/5 did not pass");
      vote.passed();
      check(!vote.isOpen() && vote.speedups() == 1, "Pass did not close the vote and count the speed-up");
      System.out.println("PASS: one vote per player; 4 of 5 passes and closes the vote");

      vote.open();
      vote.vote(online.get(0), online, 80);
      vote.vote(online.get(1), online, 80);
      vote.vote(online.get(2), online, 80);
      check(!vote.passes(online, 80), "3 of 5 passed");
      List<UUID> afterLeave = new ArrayList<>(online.subList(0, 4));   // player 4 (a no) leaves: 3 of 4 needs 4
      check(!vote.passes(afterLeave, 80), "3 of 4 passed");
      List<UUID> afterTwoLeave = new ArrayList<>(online.subList(0, 3)); // only yes voters left: 3 of 3
      check(vote.passes(afterTwoLeave, 80), "3 of 3 did not pass after others left");
      List<UUID> voterLeft = new ArrayList<>(online.subList(1, 5));     // a yes voter leaves: 2 of 4
      check(vote.yesCount(voterLeft) == 2 && !vote.passes(voterLeft, 80), "Offline yes vote still counted");
      System.out.println("PASS: offline voters don't count; players leaving can push it over the line");

      vote.reset();
      check(!vote.isOpen() && vote.speedups() == 0, "Reset did not clear the round");
      System.out.println("PASS: everything resets at round end");
   }
}
