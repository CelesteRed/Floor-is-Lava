package com.lavarising.v2;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Random;
import org.bukkit.ChatColor;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * Lucky Lava Rush item behaviour: owned/timed spawn-egg mobs (placed or launched on an egg-disguised pearl),
 * launchable fireballs, 1-minute enchanted apples, totems that lift you above the lava, and ender pearls you ride.
 * Settings live in gamemodes/lucky-lava-rush.yml; every key has a default here.
 */
public final class LuckyFeatures implements Listener {
   static final NamespacedKey MOB_OWNER = new NamespacedKey("lavarising", "lucky-mob-owner");
   static final NamespacedKey EGG_TYPE = new NamespacedKey("lavarising", "lucky-egg-type");
   static final NamespacedKey EGG_OWNER = new NamespacedKey("lavarising", "lucky-egg-owner");
   static final NamespacedKey SWAP_SNOWBALL = new NamespacedKey("lavarising", "swap-snowball");
   static final NamespacedKey LUCKY_FIREBALL = new NamespacedKey("lavarising", "lucky-fireball");
   private static final Map<String, Integer> DEFAULT_TIMED_MOBS = Map.of(
      "PIGLIN_BRUTE", 30, "WITHER_SKELETON", 30, "HOGLIN", 30, "ZOGLIN", 30, "BLAZE", 30,
      "GHAST", 30, "CREEPER", 30, "PHANTOM", 30, "SHULKER", 30, "ENDERMAN", 30
   );
   private final LavaRisingPlugin plugin;
   private final Map<UUID, LuckyFeatures.SummonedMob> summoned = new HashMap<>();
   /** Player -> the pearl they are riding; while it flies they can't dismount. */
   private final Map<UUID, UUID> pearlRiders = new HashMap<>();
   private BukkitTask ticker;

   public LuckyFeatures(LavaRisingPlugin plugin) {
      this.plugin = plugin;
   }

   private FileConfiguration config() {
      return this.plugin.gamemodes().settings(GameModeType.LUCKY_LAVA_RUSH).config();
   }

   private boolean active(Player player) {
      GameManager game = this.plugin.game();
      return game.activeMode() == GameModeType.LUCKY_LAVA_RUSH && game.isLavaRising() && game.isActivePlayer(player);
   }

   // ---------------------------------------------------------------- right-click items

   @EventHandler(priority = EventPriority.HIGH)
   public void onUse(PlayerInteractEvent event) {
      Action action = event.getAction();
      ItemStack item = event.getItem();
      if (item == null || action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK || !this.active(event.getPlayer())) {
         return;
      }

      Player player = event.getPlayer();
      Material material = item.getType();
      if (material == Material.FIRE_CHARGE) {
         event.setCancelled(true);
         this.launchFireball(player);
         this.consume(player, event.getHand(), item);
      } else if (material.name().endsWith("_SPAWN_EGG")) {
         EntityType type = eggType(material);
         if (type == null) {
            return;
         }

         event.setCancelled(true);
         if (!this.canSummon(player, type)) {
            return;
         }

         if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block target = event.getClickedBlock().getRelative(event.getBlockFace());
            if (this.summon(player.getUniqueId(), player.getName(), type, target.getLocation().add(0.5, 0.0, 0.5)) != null) {
               this.consume(player, event.getHand(), item);
            }
         } else {
            this.launchEgg(player, type, item);
            this.consume(player, event.getHand(), item);
         }
      }
   }

   private void consume(Player player, EquipmentSlot hand, ItemStack used) {
      if (player.getGameMode() == GameMode.CREATIVE) {
         return;
      }

      ItemStack held = hand == EquipmentSlot.OFF_HAND ? player.getInventory().getItemInOffHand() : player.getInventory().getItemInMainHand();
      if (held.isSimilar(used)) {
         held.setAmount(held.getAmount() - 1);
         if (hand == EquipmentSlot.OFF_HAND) {
            player.getInventory().setItemInOffHand(held.getAmount() <= 0 ? null : held);
         } else {
            player.getInventory().setItemInMainHand(held.getAmount() <= 0 ? null : held);
         }
      }
   }

   private void launchFireball(Player player) {
      FileConfiguration config = this.config();
      Vector direction = player.getEyeLocation().getDirection().normalize();
      Fireball fireball = player.launchProjectile(Fireball.class);
      fireball.setDirection(direction);
      fireball.setVelocity(direction.clone().multiply(config.getDouble("fireball.speed", 1.5)));
      fireball.setYield((float)config.getDouble("fireball.yield", 2.0));
      fireball.setIsIncendiary(config.getBoolean("fireball.incendiary", false));
      fireball.getPersistentDataContainer().set(LUCKY_FIREBALL, PersistentDataType.STRING, player.getUniqueId().toString());
      player.getWorld().playSound(player.getLocation(), Sound.ENTITY_GHAST_SHOOT, 1.0F, 1.0F);
   }

   // ---------------------------------------------------------------- fireball launching (Hypixel-style)

   /** A Lucky fireball's explosion throws nearby round players away from it and upward (fireball jumps). */
   @EventHandler(priority = EventPriority.MONITOR)
   public void onFireballExplode(EntityExplodeEvent event) {
      if (!(event.getEntity() instanceof Fireball fireball)) {
         return;
      }

      String owner = fireball.getPersistentDataContainer().get(LUCKY_FIREBALL, PersistentDataType.STRING);
      FileConfiguration config = this.config();
      if (owner == null || !config.getBoolean("fireball.launch.enabled", true)) {
         return;
      }

      Location center = event.getLocation().clone();
      World world = center.getWorld();
      double radius = config.getDouble("fireball.launch.radius", 4.0);
      double horizontal = config.getDouble("fireball.launch.horizontal", 1.3);
      double vertical = config.getDouble("fireball.launch.vertical", 1.2);
      boolean othersBeforePvp = config.getBoolean("fireball.launch.launchOthersBeforePvp", false);
      if (world == null || radius <= 0.0) {
         return;
      }

      // Next tick, so the vanilla explosion knockback doesn't overwrite the launch.
      this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
         GameManager game = this.plugin.game();
         for (Player player : world.getPlayers()) {
            boolean thrower = player.getUniqueId().toString().equals(owner);
            if (player.isDead() || player.getGameMode() == GameMode.SPECTATOR || !game.isActivePlayer(player)
               || !thrower && !othersBeforePvp && !game.isPvpEnabled()) {
               continue;
            }

            Vector launch = launchVelocity(center.toVector(), player.getLocation().toVector().add(new Vector(0.0, 0.9, 0.0)), radius, horizontal, vertical);
            if (launch != null) {
               this.pearlRiders.remove(player.getUniqueId());
               if (player.getVehicle() != null) {
                  player.leaveVehicle();
               }

               player.setVelocity(launch);
               player.setFallDistance(0.0F);
            }
         }
      });
   }

   /**
    * Launch velocity for a player whose centre is at {@code body}, from an explosion at {@code explosion}: away from it
    * horizontally and always upward, strongest at the centre (100%) fading to 50% at the edge. Null outside the radius.
    */
   static Vector launchVelocity(Vector explosion, Vector body, double radius, double horizontal, double vertical) {
      Vector offset = body.clone().subtract(explosion);
      double distance = offset.length();
      if (distance >= radius) {
         return null;
      }

      double strength = 1.0 - distance / radius * 0.5;
      Vector flat = new Vector(offset.getX(), 0.0, offset.getZ());
      Vector push = flat.lengthSquared() < 1.0E-6 ? new Vector(0, 0, 0) : flat.normalize().multiply(horizontal * strength);
      push.setY(vertical * strength);
      return push;
   }

   /** The thrower only takes a fraction of their own fireball's explosion damage, so fireball jumps are worth it. */
   @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
   public void onFireballSelfDamage(EntityDamageByEntityEvent event) {
      if (event.getDamager() instanceof Fireball fireball) {
         String owner = fireball.getPersistentDataContainer().get(LUCKY_FIREBALL, PersistentDataType.STRING);
         if (owner != null && owner.equals(event.getEntity().getUniqueId().toString())) {
            double factor = Math.max(0.0, Math.min(1.0, this.config().getDouble("fireball.launch.selfDamageMultiplier", 0.25)));
            event.setDamage(event.getDamage() * factor);
         }
      }
   }

   // ---------------------------------------------------------------- spawn eggs

   static EntityType eggType(Material egg) {
      String name = egg.name();
      if (!name.endsWith("_SPAWN_EGG")) {
         return null;
      }

      try {
         EntityType type = EntityType.valueOf(name.substring(0, name.length() - "_SPAWN_EGG".length()));
         return type.isSpawnable() && type.getEntityClass() != null && LivingEntity.class.isAssignableFrom(type.getEntityClass()) ? type : null;
      } catch (IllegalArgumentException var3) {
         return null;
      }
   }

   private boolean canSummon(Player player, EntityType type) {
      for (String blocked : this.config().getStringList("spawnEggs.blocked")) {
         if (blocked.trim().equalsIgnoreCase(type.name())) {
            player.sendActionBar(ChatColor.RED + "That mob can't be summoned.");
            return false;
         }
      }

      if (Enemy.class.isAssignableFrom(type.getEntityClass()) && player.getWorld().getDifficulty() == Difficulty.PEACEFUL) {
         player.sendActionBar(ChatColor.RED + "Hostile mobs can't be summoned until PVP turns on.");
         return false;
      } else {
         return true;
      }
   }

   private void launchEgg(Player player, EntityType type, ItemStack egg) {
      Location eye = player.getEyeLocation();
      Vector direction = eye.getDirection().normalize();
      double speed = this.config().getDouble("spawnEggs.launchSpeed", 1.5);
      ItemStack shown = egg.clone();
      shown.setAmount(1);
      // No shooter: a pearl with an owner would teleport them on landing. Starting a block ahead keeps it off the thrower.
      player.getWorld().spawn(eye.clone().add(direction.clone().multiply(1.0)), EnderPearl.class, pearl -> {
         pearl.setItem(shown);
         pearl.setVelocity(direction.clone().multiply(speed));
         PersistentDataContainer data = pearl.getPersistentDataContainer();
         data.set(EGG_TYPE, PersistentDataType.STRING, type.name());
         data.set(EGG_OWNER, PersistentDataType.STRING, player.getUniqueId() + ";" + player.getName());
      });
      player.getWorld().playSound(player.getLocation(), Sound.ENTITY_EGG_THROW, 1.0F, 0.8F);
   }

   @EventHandler(priority = EventPriority.HIGHEST)
   public void onProjectileHit(ProjectileHitEvent event) {
      if (!(event.getEntity() instanceof EnderPearl pearl)) {
         return;
      }

      PersistentDataContainer data = pearl.getPersistentDataContainer();
      String typeName = data.get(EGG_TYPE, PersistentDataType.STRING);
      if (typeName != null) {
         event.setCancelled(true);
         pearl.remove();
         String owner = data.get(EGG_OWNER, PersistentDataType.STRING);
         GameManager game = this.plugin.game();
         if (owner == null || game.activeMode() != GameModeType.LUCKY_LAVA_RUSH || !game.isLavaRising()) {
            return;
         }

         Location where;
         if (event.getHitBlock() != null && event.getHitBlockFace() != null) {
            where = event.getHitBlock().getRelative(event.getHitBlockFace()).getLocation().add(0.5, 0.0, 0.5);
         } else if (event.getHitEntity() != null) {
            where = event.getHitEntity().getLocation();
         } else {
            where = pearl.getLocation();
         }

         try {
            String[] parts = owner.split(";", 2);
            this.summon(UUID.fromString(parts[0]), parts.length > 1 ? parts[1] : "Someone", EntityType.valueOf(typeName), where);
         } catch (IllegalArgumentException var9) {
            this.plugin.logGame("Lucky egg pearl had bad data: " + typeName + " / " + owner);
         }
      } else if (!pearl.getPassengers().isEmpty()) {
         // Ridden pearl: get off first so the vanilla landing teleport moves the rider normally.
         for (Entity passenger : pearl.getPassengers()) {
            this.pearlRiders.remove(passenger.getUniqueId());
         }

         pearl.eject();
      }
   }

   LivingEntity summon(UUID ownerId, String ownerName, EntityType type, Location location) {
      World world = location.getWorld();
      if (world == null) {
         return null;
      }

      FileConfiguration config = this.config();
      int seconds = this.timerSeconds(config, type);
      String baseName = ChatColor.translateAlternateColorCodes(
         '&', config.getString("spawnEggs.nameFormat", "&6{player}'s {mob}").replace("{player}", ownerName).replace("{mob}", readableName(type))
      );
      Entity spawned = world.spawn(location, type.getEntityClass(), SpawnReason.SPAWNER_EGG, entity -> {
         entity.getPersistentDataContainer().set(MOB_OWNER, PersistentDataType.STRING, ownerId.toString());
         entity.setCustomNameVisible(true);
         entity.setCustomName(baseName + this.timerSuffix(config, seconds));
         if (entity instanceof LivingEntity living) {
            living.setRemoveWhenFarAway(false);
         }
      });
      if (!(spawned instanceof LivingEntity living) || !spawned.isValid()) {
         return null;
      }

      this.summoned.put(spawned.getUniqueId(), new LuckyFeatures.SummonedMob(living, baseName, seconds));
      world.spawnParticle(Particle.POOF, location.clone().add(0.0, 0.5, 0.0), 12, 0.3, 0.3, 0.3, 0.02);
      this.startTicker();
      return living;
   }

   private int timerSeconds(FileConfiguration config, EntityType type) {
      ConfigurationSection timed = config.getConfigurationSection("spawnEggs.timedMobs");
      if (timed == null) {
         return DEFAULT_TIMED_MOBS.getOrDefault(type.name(), -1);
      }

      for (String key : timed.getKeys(false)) {
         if (key.equalsIgnoreCase(type.name())) {
            return Math.max(1, timed.getInt(key));
         }
      }

      return -1;
   }

   private String timerSuffix(FileConfiguration config, int seconds) {
      return seconds < 0 ? "" : ChatColor.translateAlternateColorCodes('&', config.getString("spawnEggs.timerFormat", " &7({seconds}s)").replace("{seconds}", Integer.toString(seconds)));
   }

   static String readableName(EntityType type) {
      StringBuilder sb = new StringBuilder();

      for (String part : type.name().toLowerCase(Locale.ROOT).split("_")) {
         if (!part.isEmpty()) {
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
         }
      }

      return sb.toString().trim();
   }

   private void startTicker() {
      if (this.ticker == null) {
         this.ticker = this.plugin.getServer().getScheduler().runTaskTimer(this.plugin, this::tick, 20L, 20L);
      }
   }

   void tick() {
      boolean roundOver = !this.plugin.game().isRoundActive();
      FileConfiguration config = this.config();
      Iterator<LuckyFeatures.SummonedMob> iterator = this.summoned.values().iterator();

      while (iterator.hasNext()) {
         LuckyFeatures.SummonedMob mob = iterator.next();
         LivingEntity entity = mob.entity;
         if (!entity.isValid() || entity.isDead()) {
            iterator.remove();
         } else if (roundOver) {
            entity.remove();
            iterator.remove();
         } else if (mob.secondsLeft > 0) {
            mob.secondsLeft--;
            if (mob.secondsLeft <= 0) {
               entity.getWorld().spawnParticle(Particle.POOF, entity.getLocation().add(0.0, 0.8, 0.0), 20, 0.4, 0.6, 0.4, 0.03);
               entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8F, 1.2F);
               entity.remove();
               iterator.remove();
            } else {
               entity.setCustomName(mob.baseName + this.timerSuffix(config, mob.secondsLeft));
            }
         }
      }

      if (this.summoned.isEmpty() && this.ticker != null) {
         this.ticker.cancel();
         this.ticker = null;
      }
   }

   public void shutdown() {
      for (LuckyFeatures.SummonedMob mob : new ArrayList<>(this.summoned.values())) {
         mob.entity.remove();
      }

      this.summoned.clear();
      if (this.ticker != null) {
         this.ticker.cancel();
         this.ticker = null;
      }
   }

   /** A summoned mob never goes after the player who summoned it. */
   @EventHandler(ignoreCancelled = true)
   public void onTarget(EntityTargetLivingEntityEvent event) {
      String owner = event.getEntity().getPersistentDataContainer().get(MOB_OWNER, PersistentDataType.STRING);
      if (owner != null && event.getTarget() != null && owner.equals(event.getTarget().getUniqueId().toString())) {
         event.setCancelled(true);
         if (event.getEntity() instanceof Mob mob && mob.getTarget() == event.getTarget()) {
            mob.setTarget(null);
         }
      }
   }

   // ---------------------------------------------------------------- swap snowballs

   @EventHandler(priority = EventPriority.HIGHEST)
   public void onSwapHit(ProjectileHitEvent event) {
      if (event.getEntity() instanceof Snowball ball
         && LuckyLootTable.isSwapSnowball(ball.getItem())
         && ball.getShooter() instanceof Player thrower
         && event.getHitEntity() instanceof Player target) {
         this.trySwap(thrower, target);
      }
   }

   /** Swaps thrower and target (each keeps facing their own way). Both must be alive in the round, and PVP on by default. */
   boolean trySwap(Player thrower, Player target) {
      GameManager game = this.plugin.game();
      if (thrower.getUniqueId().equals(target.getUniqueId())
         || !this.active(thrower)
         || !game.isActivePlayer(target)
         || thrower.isDead()
         || target.isDead()
         || target.getGameMode() == GameMode.SPECTATOR) {
         return false;
      } else if (this.config().getBoolean("swapSnowball.requirePvp", true) && !game.isPvpEnabled()) {
         thrower.sendActionBar(ChatColor.RED + "Swap Snowballs work once PVP is on.");
         return false;
      } else {
         Location from = thrower.getLocation();
         Location to = target.getLocation();
         Location throwerDest = to.clone();
         throwerDest.setYaw(from.getYaw());
         throwerDest.setPitch(from.getPitch());
         Location targetDest = from.clone();
         targetDest.setYaw(to.getYaw());
         targetDest.setPitch(to.getPitch());

         for (Player player : List.of(thrower, target)) {
            this.pearlRiders.remove(player.getUniqueId());
            if (player.getVehicle() != null) {
               player.leaveVehicle();
            }
         }

         thrower.teleport(throwerDest);
         target.teleport(targetDest);
         thrower.setFallDistance(0.0F);
         target.setFallDistance(0.0F);
         if (throwerDest.getWorld() != null) {
            throwerDest.getWorld().playSound(throwerDest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0F, 1.2F);
            throwerDest.getWorld().playSound(targetDest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0F, 1.2F);
         }

         thrower.sendMessage(ChatColor.AQUA + "You swapped places with " + target.getName() + "!");
         target.sendMessage(ChatColor.AQUA + thrower.getName() + " swapped places with you!");
         return true;
      }
   }

   // ---------------------------------------------------------------- ender pearls: ride them

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onLaunch(ProjectileLaunchEvent event) {
      if (event.getEntity() instanceof EnderPearl pearl
         && pearl.getShooter() instanceof Player player
         && this.active(player)
         && !pearl.getPersistentDataContainer().has(EGG_TYPE)
         && this.config().getBoolean("enderPearl.ride", true)) {
         this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            if (pearl.isValid() && player.isOnline() && !player.isDead() && player.getVehicle() == null) {
               if (pearl.addPassenger(player)) {
                  this.pearlRiders.put(player.getUniqueId(), pearl.getUniqueId());
               }
            }
         });
      }
   }

   /** Riders can't get off their pearl mid-flight (sneak to dismount is blocked) until it lands or is gone. */
   @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
   public void onDismount(EntityDismountEvent event) {
      UUID pearlId = this.pearlRiders.get(event.getEntity().getUniqueId());
      if (pearlId != null) {
         Entity vehicle = event.getDismounted();
         boolean stillFlying = vehicle.getUniqueId().equals(pearlId)
            && vehicle.isValid()
            && !vehicle.isDead()
            && event.getEntity().isValid()
            && !event.getEntity().isDead()
            && this.config().getBoolean("enderPearl.lockRider", true);
         if (stillFlying && event.isCancellable()) {
            event.setCancelled(true);
         } else {
            this.pearlRiders.remove(event.getEntity().getUniqueId());
         }
      }
   }

   // ---------------------------------------------------------------- enchanted golden apple: 1 minute of immunity

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onConsume(PlayerItemConsumeEvent event) {
      Player player = event.getPlayer();
      if (event.getItem().getType() == Material.ENCHANTED_GOLDEN_APPLE && this.active(player)) {
         int maxTicks = Math.max(1, this.config().getInt("enchantedApple.maxEffectSeconds", 60)) * 20;
         this.plugin.getServer().getScheduler().runTask(this.plugin, () -> capEffects(player, maxTicks));
      }
   }

   static void capEffects(Player player, int maxTicks) {
      for (PotionEffectType type : List.of(PotionEffectType.ABSORPTION, PotionEffectType.RESISTANCE, PotionEffectType.FIRE_RESISTANCE)) {
         PotionEffect effect = player.getPotionEffect(type);
         if (effect != null && !effect.isInfinite() && effect.getDuration() > maxTicks) {
            player.removePotionEffect(type);
            player.addPotionEffect(new PotionEffect(type, maxTicks, effect.getAmplifier(), effect.isAmbient(), effect.hasParticles(), effect.hasIcon()));
         }
      }
   }

   // ---------------------------------------------------------------- totem of undying: lift above the lava

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onResurrect(EntityResurrectEvent event) {
      if (event.getEntity() instanceof Player player && this.active(player)) {
         this.plugin.getServer().getScheduler().runTask(this.plugin, () -> {
            if (player.isOnline() && !player.isDead() && this.active(player)) {
               this.liftAboveLava(player);
            }
         });
      }
   }

   void liftAboveLava(Player player) {
      FileConfiguration config = this.config();
      World world = player.getWorld();
      int above = Math.max(1, config.getInt("totem.blocksAboveLava", 10));
      WorldBorder border = world.getWorldBorder();
      int[] column = randomColumn(border.getCenter().getX(), border.getCenter().getZ(), border.getSize(), ThreadLocalRandom.current());
      int x = column[0];
      int z = column[1];
      int maxBlockY = Math.min(world.getMaxHeight() - 1, this.plugin.getConfig().getInt("round.buildCapY", 200));
      int platformY = platformY(this.plugin.game().currentY(), above, world.getMinHeight(), maxBlockY);

      // Inside terrain (lava still underground)? Climb to the first open 2-block gap, but never past the height limit.
      while (platformY < maxBlockY
         && (!world.getBlockAt(x, platformY + 1, z).isPassable() || !world.getBlockAt(x, platformY + 2, z).isPassable())) {
         platformY++;
      }

      Block platform = world.getBlockAt(x, platformY, z);
      if (platform.isPassable() || platform.isLiquid()) {
         platform.setType(platformMaterial(config));
      }

      Location target = new Location(world, x + 0.5, platformY + 1, z + 0.5, player.getLocation().getYaw(), player.getLocation().getPitch());
      this.pearlRiders.remove(player.getUniqueId());
      if (player.getVehicle() != null) {
         player.leaveVehicle();
      }

      player.teleport(target);
      player.setVelocity(new Vector(0, 0, 0));
      player.setFallDistance(0.0F);
      player.setFireTicks(0);
      // The totem's own Fire Resistance would make lava harmless; the lift replaces it. Vanilla clears every effect
      // when a totem pops, so this only ever removes the totem's copy.
      if (config.getBoolean("totem.removeFireResistance", true)) {
         player.removePotionEffect(PotionEffectType.FIRE_RESISTANCE);
      }
      world.playSound(target, Sound.ITEM_TOTEM_USE, 0.6F, 1.2F);
      player.sendActionBar(ChatColor.GOLD + "Your totem lifted you above the lava!");
   }

   /** A random block column inside the border (1.5 blocks in from the edge; the centre when the border is tiny). */
   static int[] randomColumn(double centerX, double centerZ, double borderSize, Random random) {
      double half = Math.max(0.0, borderSize / 2.0 - 1.5);
      int x = (int)Math.floor(centerX + (random.nextDouble() * 2.0 - 1.0) * half);
      int z = (int)Math.floor(centerZ + (random.nextDouble() * 2.0 - 1.0) * half);
      return new int[]{x, z};
   }

   /** The block the player lands on: blocksAboveLava over the lava top, but at most the height limit itself. */
   static int platformY(int lavaY, int blocksAbove, int minY, int maxBlockY) {
      return Math.max(minY, Math.min(maxBlockY, lavaY + blocksAbove - 1));
   }

   /**
    * The platform block: totem.platformBlock, else the mode's building block, else stone. It must be solid and not a log,
    * leaf or wood block, because LavaRising's lava repair turns those back into lava once the lava covers them.
    */
   private Material platformMaterial(FileConfiguration config) {
      Material block = Material.matchMaterial(config.getString("totem.platformBlock", ""));
      if (!safePlatform(block)) {
         block = this.plugin.gamemodes().settings(GameModeType.LUCKY_LAVA_RUSH).buildingBlock(Material.STONE);
      }

      return safePlatform(block) ? block : Material.STONE;
   }

   private static boolean safePlatform(Material block) {
      if (block == null || !block.isBlock() || !block.isSolid() || block.hasGravity()) {
         return false;
      } else {
         String name = block.name();
         return !name.endsWith("_LOG") && !name.endsWith("_WOOD") && !name.endsWith("_LEAVES") && !name.endsWith("_STEM") && !name.endsWith("_HYPHAE")
            && !name.endsWith("_DOOR") && !name.endsWith("_TRAPDOOR");
      }
   }

   private static final class SummonedMob {
      final LivingEntity entity;
      final String baseName;
      int secondsLeft;

      SummonedMob(LivingEntity entity, String baseName, int secondsLeft) {
         this.entity = entity;
         this.baseName = baseName;
         this.secondsLeft = secondsLeft;
      }
   }
}
