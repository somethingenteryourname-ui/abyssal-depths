package dev.abyssaldepths.entity.boss;

import dev.abyssaldepths.entity.AbyssCreature;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * What every structure boss shares: it sleeps in its arena until a player comes
 * close, wakes up with a roar, shows a boss bar, stays near its arena and goes
 * back to sleep (fully healed) if everyone leaves.
 */
public final class BossBrain {
    public static final int AWAKEN_TICKS = 70;

    private final AbyssCreature mob;
    private final ServerBossBar bar;
    private final double wakeRadius;
    private final double arenaRadius;
    private final SoundEvent roar;
    @Nullable private BlockPos home;
    private int awaken = -1;
    private int lonely;
    private int phase;

    public BossBrain(AbyssCreature mob, BossBar.Color color, double wakeRadius, double arenaRadius, SoundEvent roar) {
        this.mob = mob;
        this.wakeRadius = wakeRadius;
        this.arenaRadius = arenaRadius;
        this.roar = roar;
        this.bar = new ServerBossBar(mob.getType().getName(), color, BossBar.Style.NOTCHED_10);
        this.bar.setVisible(false);
    }

    public BlockPos home() {
        if (this.home == null) this.home = this.mob.getBlockPos();
        return this.home;
    }

    public Vec3d homeCenter() {
        BlockPos h = this.home();
        return new Vec3d(h.getX() + 0.5, h.getY() + this.mob.getHeight() * 0.5, h.getZ() + 0.5);
    }

    public double arenaRadius() {
        return this.arenaRadius;
    }

    public boolean awakening() {
        return this.awaken >= 0;
    }

    /** 0 = full health, 1 = below two thirds, 2 = below one third. */
    public int phase() {
        return this.phase;
    }

    public void setHome(BlockPos pos) {
        this.home = pos;
    }

    public void startTracking(ServerPlayerEntity player) {
        this.bar.addPlayer(player);
    }

    public void stopTracking(ServerPlayerEntity player) {
        this.bar.removePlayer(player);
    }

    public void onDeath(ServerWorld world) {
        this.bar.setPercent(0.0F);
        this.bar.clearPlayers();
        Text msg = Text.translatable("boss.abyssaldepths.defeated", this.mob.getDisplayName()).formatted(Formatting.AQUA);
        for (ServerPlayerEntity p : world.getPlayers(p -> p.squaredDistanceTo(this.mob) < 128 * 128)) {
            p.sendMessage(msg, false);
        }
    }

    /**
     * Runs every server tick. Returns true when the boss is awake and its own
     * fight logic should run.
     */
    public boolean tick(ServerWorld world) {
        this.home();
        this.bar.setPercent(this.mob.getHealth() / this.mob.getMaxHealth());
        if (this.mob.isDormant()) {
            this.bar.setVisible(this.awaken >= 0);
            if (this.awaken >= 0) {
                this.awakenTick(world);
                return false;
            }
            if (this.mob.age % 10 == 0) {
                PlayerEntity p = world.getClosestPlayer(this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.wakeRadius, AbyssCreature::isPlayerTarget);
                if (p != null) this.beginAwaken(world);
            }
            if (this.mob.age % 40 == 0) {
                world.spawnParticles(ParticleTypes.BUBBLE, this.mob.getX(), this.mob.getY() + this.mob.getHeight(), this.mob.getZ(), 6, 0.6, 0.2, 0.6, 0.02);
            }
            return false;
        }
        this.bar.setVisible(true);
        float hp = this.mob.getHealth() / this.mob.getMaxHealth();
        this.phase = hp < 0.34F ? 2 : hp < 0.67F ? 1 : 0;
        boolean anyone = world.getClosestPlayer(this.homeCenter().x, this.homeCenter().y, this.homeCenter().z, this.arenaRadius + 24.0, AbyssCreature::isPlayerTarget) != null;
        this.lonely = anyone ? 0 : this.lonely + 1;
        if (this.lonely > 600) {
            this.reset(world);
            return false;
        }
        return true;
    }

    /** Woken by a player getting close, or by being hit. */
    public void beginAwaken(ServerWorld world) {
        if (this.awaken >= 0 || !this.mob.isDormant()) return;
        this.awaken = AWAKEN_TICKS;
        this.mob.playSpecial(world);
        world.playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.roar, SoundCategory.HOSTILE, 6.0F, 0.55F);
        for (ServerPlayerEntity p : world.getPlayers(p -> p.squaredDistanceTo(this.mob) < 64 * 64)) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 80, 0), this.mob);
            p.sendMessage(Text.translatable("boss.abyssaldepths.awakens", this.mob.getDisplayName()).formatted(Formatting.DARK_AQUA), true);
        }
    }

    private void awakenTick(ServerWorld world) {
        double r = this.mob.getWidth();
        world.spawnParticles(ParticleTypes.BUBBLE_COLUMN_UP, this.mob.getX(), this.mob.getY() + 0.5, this.mob.getZ(), 8, r, this.mob.getHeight() * 0.5, r, 0.1);
        if (this.awaken % 20 == 0) {
            world.spawnParticles(ParticleTypes.SONIC_BOOM, this.mob.getX(), this.mob.getY() + this.mob.getHeight() * 0.5, this.mob.getZ(), 1, 0, 0, 0, 0);
        }
        if (--this.awaken < 0) {
            this.mob.setDormant(false);
            this.bar.setVisible(true);
            world.playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.roar, SoundCategory.HOSTILE, 6.0F, 0.75F);
        }
    }

    /** Everyone left: heal, swim home and fall asleep again. */
    public void reset(ServerWorld world) {
        this.lonely = 0;
        this.awaken = -1;
        this.mob.setHealth(this.mob.getMaxHealth());
        this.mob.setTarget(null);
        this.mob.setDormant(true);
        this.bar.setVisible(false);
        Vec3d h = this.homeCenter();
        this.mob.refreshPositionAndAngles(h.x, this.home().getY(), h.z, this.mob.getYaw(), 0.0F);
        this.mob.setVelocity(Vec3d.ZERO);
    }

    public boolean outsideArena(Vec3d p) {
        return p.squaredDistanceTo(this.homeCenter()) > this.arenaRadius * this.arenaRadius;
    }

    public void write(WriteView view) {
        BlockPos h = this.home();
        view.putInt("HomeX", h.getX());
        view.putInt("HomeY", h.getY());
        view.putInt("HomeZ", h.getZ());
    }

    public void read(ReadView view) {
        int y = view.getInt("HomeY", Integer.MIN_VALUE);
        if (y != Integer.MIN_VALUE) {
            this.home = new BlockPos(view.getInt("HomeX", 0), y, view.getInt("HomeZ", 0));
        }
    }

    public void rename(Text name) {
        this.bar.setName(name);
    }
}
