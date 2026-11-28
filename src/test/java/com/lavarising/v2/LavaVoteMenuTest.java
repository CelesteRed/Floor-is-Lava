package com.lavarising.v2;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Vote menu: large chest, modes spaced one slot apart, preview ignores clicks; editor moves/swaps/toggles. */
public final class LavaVoteMenuTest {
   private static void check(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   @SuppressWarnings("unchecked")
   private static <T> T field(Object target, String name) throws Exception {
      Field field = target.getClass().getDeclaredField(name);
      field.setAccessible(true);
      return (T)field.get(target);
   }

   public static void main(String[] args) throws Exception {
      // Spacing: 9 modes -> 5 on row 1, 4 on row 3, never side by side, empty row between.
      List<Integer> auto = VoteGuiLayout.autoSlots(9);
      check(auto.equals(List.of(9, 11, 13, 15, 17, 28, 30, 32, 34)), "Unexpected auto layout " + auto);
      for (int a : auto) {
         for (int b : auto) {
            if (a != b && a / 9 == b / 9) check(Math.abs(a - b) >= 2, "Modes side by side: " + a + "," + b);
            if (a != b && a / 9 != b / 9) check(Math.abs(a / 9 - b / 9) >= 2, "Mode rows touch: " + a + "," + b);
         }
      }
      check(VoteGuiLayout.autoSlots(3).equals(List.of(20, 22, 24)), "Small layout not centred: " + VoteGuiLayout.autoSlots(3));
      System.out.println("PASS: auto layout puts one empty slot between modes and an empty row between rows");

      Map<GameModeType, Integer> saved = new HashMap<>();
      saved.put(GameModeType.CLASSIC, 40);
      saved.put(GameModeType.TINY, 50);
      Map<GameModeType, Integer> resolved = new VoteGuiLayout("t", Material.AIR, Material.BLACK_STAINED_GLASS_PANE, saved).resolve(Arrays.asList(GameModeType.values()));
      check(resolved.get(GameModeType.CLASSIC) == 40, "Saved slot ignored");
      check(VoteGuiLayout.isBodySlot(resolved.get(GameModeType.TINY)), "Out-of-body slot accepted");
      check(resolved.values().stream().distinct().count() == 9, "Two modes share a slot");
      System.out.println("PASS: saved slots are kept, invalid ones fall back to the auto layout");

      GamemodeService modes = mock(GamemodeService.class);
      for (GameModeType mode : GameModeType.values()) {
         GamemodeSettings settings = mock(GamemodeSettings.class);
         when(modes.settings(mode)).thenReturn(settings);
         when(settings.icon()).thenReturn(Material.DIRT);
         when(settings.enabled()).thenReturn(true);
         when(settings.coloredName()).thenReturn(mode.id());
         when(settings.displayName()).thenReturn(mode.id());
         when(settings.description()).thenReturn(Collections.emptyList());
      }

      Map<ItemStack, ItemMeta> metas = new HashMap<>();
      try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
           MockedConstruction<ItemStack> items = mockConstruction(ItemStack.class, (item, context) -> {
              ItemMeta meta = mock(ItemMeta.class);
              metas.put(item, meta);
              when(item.getItemMeta()).thenReturn(meta);
           })) {
         Inventory inventory = mock(Inventory.class);
         when(inventory.getViewers()).thenReturn(Collections.emptyList());
         bukkit.when(() -> Bukkit.createInventory(any(InventoryHolder.class), eq(54), anyString())).thenReturn(inventory);
         List<GameModeType> options = Arrays.asList(GameModeType.values());
         VoteGuiLayout.setActive(new VoteGuiLayout(VoteGuiLayout.DEFAULT_TITLE, Material.AIR, Material.BLACK_STAINED_GLASS_PANE, Map.of()));
         GamemodeVote vote = new GamemodeVote(modes, options);
         ArgumentCaptor<Integer> slots = ArgumentCaptor.forClass(Integer.class);
         ArgumentCaptor<ItemStack> placed = ArgumentCaptor.forClass(ItemStack.class);
         verify(inventory, atLeastOnce()).setItem(slots.capture(), placed.capture());
         Map<Integer, String> names = new HashMap<>();
         for (int i = 0; i < slots.getAllValues().size(); i++) {
            ItemStack item = placed.getAllValues().get(i);
            if (item == null) continue;
            ArgumentCaptor<String> name = ArgumentCaptor.forClass(String.class);
            verify(metas.get(item), atLeastOnce()).setDisplayName(name.capture());
            names.put(slots.getAllValues().get(i), name.getValue());
         }
         for (int i = 0; i < options.size(); i++) {
            check(options.get(i).id().equals(names.get(auto.get(i))), "Mode " + options.get(i).id() + " not at slot " + auto.get(i));
         }
         check(names.get(0) != null && names.get(53) != null, "Header/footer border missing");
         check(names.get(10) == null, "Gap slot between modes is not empty");
         Player player = mock(Player.class);
         when(player.getUniqueId()).thenReturn(UUID.randomUUID());
         check(vote.recordVote(player.getUniqueId(), auto.get(1)), "Mode slot not votable");
         check(!vote.recordVote(player.getUniqueId(), 10), "Gap slot accepted a vote");
         check(vote.hasVoted(player), "Click on a mode did not register a vote");
         vote.open(player);
         verify(player).openInventory(inventory);
         System.out.println("PASS: vote menu is a 54-slot chest with every mode at its spaced slot, voting works");

         GamemodeVote preview = new GamemodeVote(modes, options, VoteGuiLayout.active(), true);
         check(!preview.recordVote(player.getUniqueId(), auto.get(0)), "Preview accepted a vote");
         check(!preview.hasVoted(player), "Preview recorded a vote");
         System.out.println("PASS: preview menu ignores clicks");

         LavaRisingPlugin plugin = mock(LavaRisingPlugin.class);
         when(plugin.gamemodes()).thenReturn(modes);
         VoteGuiEditor editor = new VoteGuiEditor(plugin);
         Map<GameModeType, Integer> editorSlots = field(editor, "slots");
         Player admin = mock(Player.class);
         PlayerInventory adminInventory = mock(PlayerInventory.class);
         when(admin.getInventory()).thenReturn(adminInventory);
         editor.handle(admin, auto.get(0), ClickType.LEFT);   // pick up classic
         editor.handle(admin, 40, ClickType.LEFT);            // drop on an empty slot
         check(editorSlots.get(GameModeType.CLASSIC) == 40, "Move to empty slot failed");
         editor.handle(admin, 40, ClickType.LEFT);            // pick classic up again
         editor.handle(admin, auto.get(1), ClickType.LEFT);   // swap with lucky-lava-rush
         check(editorSlots.get(GameModeType.CLASSIC).equals(auto.get(1)) && editorSlots.get(GameModeType.LUCKY_LAVA_RUSH) == 40, "Swap failed");
         editor.handle(admin, 40, ClickType.RIGHT);
         Map<GameModeType, Boolean> enabled = field(editor, "enabled");
         check(!enabled.get(GameModeType.LUCKY_LAVA_RUSH), "Right-click did not disable the mode");
         editor.handle(admin, VoteGuiEditor.AUTO_BUTTON, ClickType.LEFT);
         check(!VoteGuiLayout.autoSlots(8).contains(editorSlots.get(GameModeType.LUCKY_LAVA_RUSH)), "Disabled mode took an auto slot");
         check(editorSlots.get(GameModeType.CLASSIC).equals(VoteGuiLayout.autoSlots(8).get(0)), "Auto layout did not respace enabled modes");
         System.out.println("PASS: editor moves, swaps, disables, and re-spaces modes");
      }

      check(LuckyFeatures.eggType(Material.PIGLIN_BRUTE_SPAWN_EGG) == EntityType.PIGLIN_BRUTE, "Egg type mapping failed");
      check(LuckyFeatures.eggType(Material.STONE) == null, "Non-egg mapped to a mob");
      check(LuckyFeatures.readableName(EntityType.PIGLIN_BRUTE).equals("Piglin Brute"), "Mob name not readable");
      System.out.println("PASS: spawn eggs map to their mob and read as \"CelesteRed's Piglin Brute\"");
   }
}
