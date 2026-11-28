package com.lavarising.v2;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.StructureType;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.generator.structure.Structure;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.StructureSearchResult;

public final class ArenaService {
   private static final int SAFE_SURFACE_SEARCH_RADIUS = 8;
   private static final int MAX_SURFACE_SCAN_DEPTH = 12;
   private static final int MAX_SAMPLE_HEIGHT_DELTA = 18;
   private final LavaRisingPlugin plugin;
   private final ArenaStore arenaStore;
   private final Random random = new Random();
   private Set<Biome> extraAcceptedBiomes = Set.of();
   private BukkitTask searchTask;
   private int searchGeneration;

   public ArenaService(LavaRisingPlugin plugin, ArenaStore arenaStore) {
      this.plugin = plugin;
      this.arenaStore = arenaStore;
   }

   public World mainWorld() {
      String configuredWorld = this.plugin.settings().round().world();
      World world = Bukkit.getWorld(configuredWorld);
      return world != null
         ? world
         : Bukkit.getWorlds()
            .stream()
            .filter(candidate -> candidate.getEnvironment() == Environment.NORMAL)
            .filter(candidate -> !candidate.getName().equals(this.plugin.settings().lobby().world()))
            .findFirst()
            .orElse(Bukkit.getWorlds().isEmpty() ? null : (World)Bukkit.getWorlds().getFirst());
   }

   public World lobbyWorld() {
      World world = Bukkit.getWorld(this.plugin.settings().lobby().world());
      if (world != null) {
         return world;
      } else {
         return this.plugin.lobbyWorld() != null ? this.plugin.lobbyWorld().ensureLobbyWorld() : this.mainWorld();
      }
   }

   public Location lobbyLocation() {
      World world = this.lobbyWorld();
      if (world == null) {
         this.plugin.logGame("lobbyLocation: lobby world is null!");
         return null;
      } else {
         this.plugin.logGame("lobbyLocation: lobby world = " + world.getName());
         LavaConfig.Lobby lobby = this.plugin.settings().lobby();
         if (lobby.configured()) {
            Location loc = new Location(world, lobby.x(), lobby.y(), lobby.z(), lobby.yaw(), lobby.pitch());
            this.plugin.logGame("lobbyLocation: configured lobby at " + loc.getX() + "," + loc.getY() + "," + loc.getZ());
            return loc;
         } else {
            Location fallback = world.getSpawnLocation();
            this.plugin
               .logGame(
                  "lobbyLocation: using lobby world spawn (not configured) at "
                     + fallback.getX()
                     + ","
                     + fallback.getY()
                     + ","
                     + fallback.getZ()
                     + " in "
                     + world.getName()
               );
            return fallback;
         }
      }
   }

   public ArenaSelection selectArena() {
      return this.selectArena(false, Set.of());
   }

   public ArenaSelection selectArena(boolean forceVillage, Set<Biome> extraBiomes) {
      World world = this.mainWorld();
      if (world == null) {
         return null;
      } else {
         this.extraAcceptedBiomes = extraBiomes == null ? Set.of() : extraBiomes;

         try {
            LavaConfig.Round round = this.plugin.settings().round();
            int roll = this.random.nextInt(100);
            boolean tryVillage = forceVillage || roll < round.villageStartChance();
            boolean preferDesert = this.extraAcceptedBiomes.contains(Biome.DESERT);
            this.plugin
               .logGame(
                  "Arena selection: forceVillage="
                     + forceVillage
                     + ", village chance="
                     + round.villageStartChance()
                     + "%, roll="
                     + roll
                     + ", preferDesert="
                     + preferDesert
                     + "."
               );
            if (tryVillage) {
               ArenaSelection village = this.selectVillageArena(world, preferDesert);
               if (village != null) {
                  return village;
               }

               this.plugin.logGame("Arena selection: no valid village found, falling back to surface search.");
            }

            return this.selectSurfaceArena(world);
         } finally {
            this.extraAcceptedBiomes = Set.of();
         }
      }
   }

   public void selectArenaAsync(boolean forceVillage, Set<Biome> extraBiomes, Consumer<ArenaSelection> done) {
      World world = this.mainWorld();
      if (world == null) {
         done.accept(null);
      } else {
         Set<Biome> accepted = extraBiomes == null ? Set.of() : extraBiomes;
         LavaConfig.Round round = this.plugin.settings().round();
         int roll = this.random.nextInt(100);
         boolean tryVillage = forceVillage || roll < round.villageStartChance();
         boolean preferDesert = accepted.contains(Biome.DESERT);
         int gen = ++this.searchGeneration;
         this.plugin
            .logGame(
               "Async arena search: forceVillage="
                  + forceVillage
                  + ", village chance="
                  + round.villageStartChance()
                  + "%, roll="
                  + roll
                  + ", preferDesert="
                  + preferDesert
                  + "."
            );
         new ArenaService.ArenaSearch(this, world, tryVillage, preferDesert, accepted, gen, done).start();
      }
   }

   public void cancelSearch() {
      this.searchGeneration++;
      if (this.searchTask != null) {
         this.searchTask.cancel();
         this.searchTask = null;
      }

      this.extraAcceptedBiomes = Set.of();
      World world = this.mainWorld();
      if (world != null) {
         world.removePluginChunkTickets(this.plugin);
      }
   }

   private void runOnMain(Runnable action) {
      if (Bukkit.isPrimaryThread()) {
         action.run();
      } else {
         try {
            Bukkit.getScheduler().runTask(this.plugin, action);
         } catch (RuntimeException var3) {
            this.plugin.logGame("Async search continuation dropped (plugin disabling): " + var3);
         }
      }
   }

   private int validationReach() {
      int sampleDistance = Math.max(8, Math.min(48, this.plugin.settings().round().arenaDiameter() / 3));
      int treeRadius = this.plugin.settings().arenaSelection().treeCheckRadius();
      return Math.max(sampleDistance + 8, treeRadius);
   }

   private void prewarmAndValidate(World world, ArenaCenter center, String source, int gen, Set<Biome> accepted, Consumer<ArenaSelection> callback) {
      int reach = this.validationReach();
      int chunkRadius = 15 + reach >> 4;
      int centerChunkX = center.x() >> 4;
      int centerChunkZ = center.z() >> 4;
      ArrayList<int[]> ticketed = new ArrayList<>();
      ArrayList<CompletionStage> futures = new ArrayList<>();

      for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
         for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
            int chunkX = centerChunkX + dx;
            int chunkZ = centerChunkZ + dz;
            ticketed.add(new int[]{chunkX, chunkZ});
            futures.add(world.getChunkAtAsync(chunkX, chunkZ, true).thenApply(chunk -> {
               world.addPluginChunkTicket(chunkX, chunkZ, this.plugin);
               return (Chunk)chunk;
            }));
         }
      }

      CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).whenComplete((ignored, throwable) -> this.runOnMain(() -> {
         try {
            if (gen != this.searchGeneration) {
               return;
            }

            if (throwable == null) {
               this.extraAcceptedBiomes = accepted;
               callback.accept(this.validateArenaCenter(world, center, source));
               return;
            }

            this.plugin.logGame("Async pre-warm failed at " + center.x() + "," + center.z() + ": " + throwable);
            callback.accept(null);
         } finally {
            for (int[] key : ticketed) {
               world.removePluginChunkTicket(key[0], key[1], this.plugin);
            }
         }
      }));
   }

   public List<Location> participantSpawns(World world, ArenaCenter center, int count) {
      double spawnRadius = Math.max(4.0, Math.min(16.0, this.plugin.settings().round().arenaDiameter() / 8.0));
      Location centerSurface = this.safeSurfaceLocation(world, center.x() + 0.5, center.z() + 0.5);
      if (centerSurface == null) {
         centerSurface = this.emergencyAboveGround(world, center.x() + 0.5, center.z() + 0.5);
      }

      Location finalCenterSurface = centerSurface;
      return IntStream.range(0, count).mapToObj(index -> {
         double angle = (Math.PI * 2) * index / Math.max(1, count);
         double x = center.x() + 0.5 + Math.cos(angle) * spawnRadius;
         Location spawn = this.safeSurfaceLocation(world, x, center.z() + 0.5 + Math.sin(angle) * spawnRadius);
         if (spawn == null) {
            spawn = finalCenterSurface.clone();
         }

         spawn.setYaw((float)Math.toDegrees(Math.atan2(center.z() + 0.5 - spawn.getZ(), center.x() + 0.5 - spawn.getX())) - 90.0F);
         spawn.setPitch(0.0F);
         return spawn;
      }).toList();
   }

   public Set<ChunkKey> forceLoadArena(World world, ArenaCenter center) {
      HashSet<ChunkKey> loaded = new HashSet<>();
      if (!this.plugin.settings().performance().forceLoadArenaChunks()) {
         return loaded;
      } else {
         int halfDiameter = this.plugin.settings().round().arenaDiameter() / 2;
         int radiusByArena = Math.max(1, (int)Math.ceil((halfDiameter + 16) / 16.0));
         int radius = Math.max(radiusByArena, this.plugin.settings().performance().forceLoadedChunkRadius());
         int centerChunkX = center.x() >> 4;
         int centerChunkZ = center.z() >> 4;

         for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
               int chunkX = centerChunkX + dx;
               int chunkZ = centerChunkZ + dz;
               world.getChunkAt(chunkX, chunkZ).load(true);
               world.setChunkForceLoaded(chunkX, chunkZ, true);
               loaded.add(new ChunkKey(world.getName(), chunkX, chunkZ));
            }
         }

         this.plugin.logGame("Force-loaded arena chunks: radius=" + radius + ", chunks=" + loaded.size() + ".");
         return loaded;
      }
   }

   public void releaseForceLoadedChunks(Set<ChunkKey> chunkKeys) {
      for (ChunkKey key : chunkKeys) {
         World world = Bukkit.getWorld(key.worldName());
         if (world != null && world.isChunkForceLoaded(key.x(), key.z())) {
            world.setChunkForceLoaded(key.x(), key.z(), false);
         }
      }

      if (!chunkKeys.isEmpty()) {
         this.plugin.logGame("Released force-loaded arena chunks: chunks=" + chunkKeys.size() + ".");
      }

      chunkKeys.clear();
   }

   public Location safeSurfaceLocation(World world, double x, double z) {
      Location exact = this.safeSurfaceLocationAt(world, x, z);
      if (exact != null) {
         return exact;
      } else {
         int baseX = (int)Math.floor(x);
         int baseZ = (int)Math.floor(z);

         for (int radius = 1; radius <= 8; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
               for (int dz = -radius; dz <= radius; dz++) {
                  Location nearby;
                  if ((Math.abs(dx) == radius || Math.abs(dz) == radius)
                     && (nearby = this.safeSurfaceLocationAt(world, baseX + dx + 0.5, baseZ + dz + 0.5)) != null) {
                     return nearby;
                  }
               }
            }
         }

         return null;
      }
   }

   public int safeGroundY(World world, int x, int z) {
      int highest = this.surfaceTopY(world, x, z);
      int minY = Math.max(this.plugin.settings().round().minSpawnY() - 1, highest - 12);

      for (int y = Math.min(highest, world.getMaxHeight() - 3); y >= minY; y--) {
         Block ground = world.getBlockAt(x, y, z);
         if (this.isSafeSpawnSurface(ground.getType())) {
            Block feet = world.getBlockAt(x, y + 1, z);
            Block head = world.getBlockAt(x, y + 2, z);
            if (feet.isPassable() && head.isPassable()) {
               return y;
            }
         }
      }

      return Integer.MIN_VALUE;
   }

   public Location emergencyAboveGround(World world, double x, double z) {
      int blockX = (int)Math.floor(x);
      int blockZ = (int)Math.floor(z);
      int y = Math.max(this.plugin.settings().round().minSpawnY() + 1, this.surfaceTopY(world, blockX, blockZ) + 1);
      y = Math.min(y, world.getMaxHeight() - 2);
      return new Location(world, x, y, z);
   }

   private ArenaSelection selectVillageArena(World world, boolean preferDesert) {
      LavaConfig.ArenaSelectionSettings settings = this.plugin.settings().arenaSelection();
      if (world.canGenerateStructures() && settings.villageSearchAttempts() > 0) {
         for (int attempt = 0; attempt < settings.villageSearchAttempts(); attempt++) {
            Location origin = this.randomSearchOrigin(world);
            Location village = preferDesert
               ? this.locateDesertVillage(world, origin, settings.villageSearchRadiusChunks())
               : world.locateNearestStructure(origin, StructureType.VILLAGE, settings.villageSearchRadiusChunks(), false);
            if (village == null) {
               this.plugin.logGame("Village search " + (attempt + 1) + ": none found" + (preferDesert ? " (desert)." : "."));
            } else {
               ArenaCenter center = new ArenaCenter(village.getBlockX(), village.getBlockZ());
               ArenaSelection selection = this.validateArenaCenter(world, center, "village");
               if (selection != null) {
                  this.plugin.logGame("Village arena accepted: center=" + center.x() + "," + center.z() + ", biome=" + selection.biome().name() + ".");
                  return selection;
               }

               this.plugin.logGame("Village arena rejected: center=" + center.x() + "," + center.z() + ".");
            }
         }

         return null;
      } else {
         this.plugin.logGame("Village search skipped: structures disabled or attempts set to 0.");
         return null;
      }
   }

   private Location locateDesertVillage(World world, Location origin, int radiusChunks) {
      StructureSearchResult result = world.locateNearestStructure(origin, Structure.VILLAGE_DESERT, radiusChunks, false);
      return result == null ? null : result.getLocation();
   }

   private ArenaSelection selectSurfaceArena(World world) {
      LavaConfig.ArenaSelectionSettings settings = this.plugin.settings().arenaSelection();

      for (int attempt = 0; attempt < settings.maxAttempts(); attempt++) {
         Location origin = this.randomSearchOrigin(world);
         ArenaCenter center = new ArenaCenter(origin.getBlockX(), origin.getBlockZ());
         ArenaSelection selection = this.validateArenaCenter(world, center, "surface");
         if (selection != null) {
            this.plugin
               .logGame(
                  "Surface arena accepted: center="
                     + center.x()
                     + ","
                     + center.z()
                     + ", biome="
                     + selection.biome().name()
                     + ", attempt="
                     + (attempt + 1)
                     + "/"
                     + settings.maxAttempts()
                     + "."
               );
            return selection;
         }
      }

      this.plugin.logGame("Surface arena search failed after " + settings.maxAttempts() + " attempts.");
      return null;
   }

   private Location randomSearchOrigin(World world) {
      LavaConfig.ArenaSelectionSettings settings = this.plugin.settings().arenaSelection();
      LavaConfig.Lobby lobby = this.plugin.settings().lobby();
      int radiusRange = Math.max(0, settings.searchMaxRadius() - settings.searchMinRadius());
      int radius = settings.searchMinRadius() + this.random.nextInt(radiusRange + 1);
      double angle = this.random.nextDouble() * Math.PI * 2.0;
      int x = (int)Math.floor(lobby.x() + Math.cos(angle) * radius);
      int z = (int)Math.floor(lobby.z() + Math.sin(angle) * radius);
      return new Location(world, x + 0.5, world.getMinHeight() + 5, z + 0.5);
   }

   private ArenaSelection validateArenaCenter(World world, ArenaCenter center, String source) {
      if (!this.tooCloseToLobby(center) && !this.tooCloseToUsedArena(center)) {
         Location surface = this.safeSurfaceLocation(world, center.x() + 0.5, center.z() + 0.5);
         if (surface == null) {
            return null;
         } else {
            Biome biome = world.getBlockAt(surface.getBlockX(), surface.getBlockY() - 1, surface.getBlockZ()).getBiome();
            if (!this.acceptedBiome(biome)) {
               return null;
            } else {
               return !this.playableArenaSurface(world, center, surface.getBlockY()) ? null : new ArenaSelection(center, biome, source);
            }
         }
      } else {
         return null;
      }
   }

   private boolean playableArenaSurface(World world, ArenaCenter center, int centerY) {
      int sampleDistance = Math.max(8, Math.min(48, this.plugin.settings().round().arenaDiameter() / 3));

      for (int[] sample : new int[][]{{0, 0}, {sampleDistance, 0}, {-sampleDistance, 0}, {0, sampleDistance}, {0, -sampleDistance}}) {
         Location surface = this.safeSurfaceLocation(world, center.x() + sample[0] + 0.5, center.z() + sample[1] + 0.5);
         if (surface == null || Math.abs(surface.getBlockY() - centerY) > 18) {
            return false;
         }

         Biome biome = world.getBlockAt(surface.getBlockX(), surface.getBlockY() - 1, surface.getBlockZ()).getBiome();
         if (!this.acceptedBiome(biome)) {
            return false;
         }
      }

      return this.hasTreeNearby(world, center, centerY);
   }

   private boolean hasTreeNearby(World world, ArenaCenter center, int centerY) {
      int treeRadius = this.plugin.settings().arenaSelection().treeCheckRadius();
      if (treeRadius <= 0) {
         return true;
      } else {
         for (int dx = -treeRadius; dx <= treeRadius; dx += 4) {
            for (int dz = -treeRadius; dz <= treeRadius; dz += 4) {
               if (dx * dx + dz * dz <= treeRadius * treeRadius) {
                  int x = center.x() + dx;
                  int z;
                  int y = this.safeGroundY(world, x, z = center.z() + dz);
                  if (y == Integer.MIN_VALUE) {
                     y = centerY;
                  }

                  int minY = Math.max(world.getMinHeight(), y - 6);
                  int maxY = Math.min(world.getMaxHeight() - 1, y + 14);

                  for (int blockY = minY; blockY <= maxY; blockY++) {
                     if (this.isTreeMaterial(world.getBlockAt(x, blockY, z).getType())) {
                        return true;
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private boolean tooCloseToLobby(ArenaCenter center) {
      LavaConfig.Lobby lobby = this.plugin.settings().lobby();
      double minDistance = this.plugin.settings().arenaSelection().minDistanceFromLobby();
      return this.horizontalDistanceSquared(center.x(), center.z(), lobby.x(), lobby.z()) < minDistance * minDistance;
   }

   private boolean tooCloseToUsedArena(ArenaCenter center) {
      int minimumDistance = Math.max(this.plugin.settings().arenaSelection().minDistanceFromUsedArenas(), this.plugin.settings().round().arenaDiameter() + 64);
      double minimumDistanceSquared = (double)minimumDistance * minimumDistance;

      for (ArenaCenter used : this.arenaStore.usedCenters()) {
         if (center.distanceSquared(used) < minimumDistanceSquared) {
            return true;
         }
      }

      return false;
   }

   private Location safeSurfaceLocationAt(World world, double x, double z) {
      int blockX = (int)Math.floor(x);
      int groundY = this.safeGroundY(world, blockX, (int)Math.floor(z));
      return groundY == Integer.MIN_VALUE ? null : new Location(world, x, groundY + 1.0, z);
   }

   private int surfaceTopY(World world, int x, int z) {
      int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
      if (y <= world.getMinHeight()) {
         y = world.getHighestBlockYAt(x, z);
      }

      return Math.min(y, world.getMaxHeight() - 3);
   }

   private boolean isSafeSpawnSurface(Material material) {
      if (material.isSolid() && material != Material.LAVA && material != Material.WATER) {
         String name = material.name();
         return !name.endsWith("_LEAVES")
            && !name.endsWith("_LOG")
            && !name.endsWith("_WOOD")
            && !name.endsWith("_STEM")
            && !name.endsWith("_HYPHAE")
            && !name.endsWith("_TRAPDOOR")
            && !name.endsWith("_DOOR")
            && !name.endsWith("_FENCE")
            && !name.endsWith("_WALL");
      } else {
         return false;
      }
   }

   private boolean isTreeMaterial(Material material) {
      String name = material.name();
      return name.endsWith("_LEAVES")
         || name.endsWith("_LOG")
         || name.endsWith("_WOOD")
         || name.endsWith("_STEM")
         || name.endsWith("_HYPHAE")
         || name.equals("MANGROVE_ROOTS");
   }

   private boolean acceptedBiome(Biome biome) {
      return !this.plugin.settings().arenaSelection().biomeWhitelistEnabled()
         ? true
         : this.plugin.settings().arenaSelection().biomeWhitelist().contains(biome) || this.extraAcceptedBiomes.contains(biome);
   }

   private double horizontalDistanceSquared(double x1, double z1, double x2, double z2) {
      double dx = x1 - x2;
      double dz = z1 - z2;
      return dx * dx + dz * dz;
   }

   private final class ArenaSearch {
      private final World world;
      private final boolean preferDesert;
      private final Set<Biome> accepted;
      private final int gen;
      private final Consumer<ArenaSelection> done;
      private final LavaConfig.ArenaSelectionSettings settings;
      private boolean villagePhase;
      private int attempt;
      private boolean finished;
      final ArenaService this$0;

      ArenaSearch(ArenaService arenaService, World world, boolean tryVillage, boolean preferDesert, Set<Biome> accepted, int gen, Consumer<ArenaSelection> done) {
         Objects.requireNonNull(ArenaService.this);
         super();
         Objects.requireNonNull(arenaService);
         this.this$0 = arenaService;
         this.settings = this.this$0.plugin.settings().arenaSelection();
         this.world = world;
         this.preferDesert = preferDesert;
         this.accepted = accepted;
         this.gen = gen;
         this.done = done;
         this.villagePhase = tryVillage && world.canGenerateStructures() && this.settings.villageSearchAttempts() > 0;
      }

      void start() {
         this.scheduleNext();
      }

      private boolean stale() {
         return this.finished || this.gen != this.this$0.searchGeneration;
      }

      private void scheduleNext() {
         if (!this.stale()) {
            this.this$0.searchTask = Bukkit.getScheduler().runTaskLater(this.this$0.plugin, this::runAttempt, 1L);
         }
      }

      private void runAttempt() {
         if (!this.stale()) {
            if (this.villagePhase) {
               this.runVillageAttempt();
            } else {
               this.runSurfaceAttempt();
            }
         }
      }

      private void runVillageAttempt() {
         if (this.attempt >= this.settings.villageSearchAttempts()) {
            this.this$0.plugin.logGame("Async search: village phase exhausted, switching to surface.");
            this.villagePhase = false;
            this.attempt = 0;
            this.scheduleNext();
         } else {
            this.attempt++;
            Location origin = this.this$0.randomSearchOrigin(this.world);
            Location village = this.preferDesert
               ? this.this$0.locateDesertVillage(this.world, origin, this.settings.villageSearchRadiusChunks())
               : this.world.locateNearestStructure(origin, StructureType.VILLAGE, this.settings.villageSearchRadiusChunks(), false);
            if (village == null) {
               this.this$0.plugin.logGame("Async village search " + this.attempt + ": none found" + (this.preferDesert ? " (desert)." : "."));
               this.scheduleNext();
            } else {
               this.tryCandidate(new ArenaCenter(village.getBlockX(), village.getBlockZ()), "village");
            }
         }
      }

      private void runSurfaceAttempt() {
         if (this.attempt >= this.settings.maxAttempts()) {
            this.this$0.plugin.logGame("Async surface search failed after " + this.settings.maxAttempts() + " attempts.");
            this.finish(null);
         } else {
            this.attempt++;
            Location origin = this.this$0.randomSearchOrigin(this.world);
            this.tryCandidate(new ArenaCenter(origin.getBlockX(), origin.getBlockZ()), "surface");
         }
      }

      private void tryCandidate(ArenaCenter center, String source) {
         if (!this.this$0.tooCloseToLobby(center) && !this.this$0.tooCloseToUsedArena(center)) {
            this.this$0
               .prewarmAndValidate(
                  this.world,
                  center,
                  source,
                  this.gen,
                  this.accepted,
                  selection -> {
                     if (!this.stale()) {
                        if (selection != null) {
                           this.this$0
                              .plugin
                              .logGame(
                                 "Async "
                                    + source
                                    + " arena accepted: center="
                                    + center.x()
                                    + ","
                                    + center.z()
                                    + ", biome="
                                    + selection.biome().name()
                                    + ", attempt="
                                    + this.attempt
                                    + "."
                              );
                           this.finish(selection);
                        } else {
                           this.scheduleNext();
                        }
                     }
                  }
               );
         } else {
            this.scheduleNext();
         }
      }

      private void finish(ArenaSelection selection) {
         if (!this.finished) {
            this.finished = true;
            this.this$0.searchGeneration++;
            if (this.this$0.searchTask != null) {
               this.this$0.searchTask.cancel();
               this.this$0.searchTask = null;
            }

            this.this$0.extraAcceptedBiomes = Set.of();
            this.done.accept(selection);
         }
      }
   }
}
