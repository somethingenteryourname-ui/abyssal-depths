package dev.abyssaldepths.entity.boss;

import dev.abyssaldepths.entity.AbyssCreature;
import dev.abyssaldepths.entity.ModEntities;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import dev.abyssaldepths.entity.giant.MegalodonEntity;

/** Boss of the Bone Reef: a scarred, red-eyed megalodon that grows more frenzied as it bleeds. */
public class MegalodonAlphaEntity extends MegalodonEntity implements AbyssBoss {
    private final BossBrain boss = new BossBrain(this, BossBar.Color.RED, 24.0, 44.0, SoundEvents.ENTITY_RAVAGER_ROAR);

    public MegalodonAlphaEntity(EntityType<? extends MegalodonAlphaEntity> type, World world) {
        super(type, world);
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MegalodonEntity.createAttributes()
                .add(EntityAttributes.MAX_HEALTH, 700.0)
                .add(EntityAttributes.ATTACK_DAMAGE, 18.0)
                .add(EntityAttributes.ARMOR, 14.0)
                .add(EntityAttributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(EntityAttributes.FOLLOW_RANGE, 64.0);
    }

    @Override
    protected int getExperienceToDrop(ServerWorld world) {
        return 400;
    }

    @Override
    public double visualRadius() {
        return 9.0;
    }

    @Override
    protected float speedBoost() {
        return 1.0F + this.boss.phase() * 0.18F;
    }

    @Override
    protected int circleTime() {
        return Math.max(30, 80 - this.boss.phase() * 20) + this.random.nextInt(40);
    }

    @Override
    protected void brainTick(ServerWorld world) {
        if (!this.boss.tick(world)) return;
        this.checkPhase(world);
        if (this.leash()) return;
        super.brainTick(world);
        if (this.boss.phase() >= 2 && this.age % 40 == 0) {
            // blood in the water
            world.spawnParticles(ParticleTypes.DAMAGE_INDICATOR, this.getX(), this.getY() + this.getHeight() * 0.5, this.getZ(), 6, 1.5, 0.8, 1.5, 0.1);
        }
    }

    protected void onPhase(ServerWorld world, int phase) {
        this.summon(world, ModEntities.ABYSSAL_SHARK, 2 + phase, 6.0);
    }

    // ------------------------------------------------------------------ boss plumbing

    private int lastPhase;

    public BossBrain boss() {
        return this.boss;
    }

    @Override
    protected void dormantTick(ServerWorld world) {
        this.boss.tick(world);
    }

    /** Returns true when the boss should stop and swim back into its arena. */
    private boolean leash() {
        if (this.boss.outsideArena(this.getEntityPos())) {
            LivingEntity t = this.getTarget();
            if (t == null || this.boss.outsideArena(t.getEntityPos())) {
                this.setTarget(null);
                this.setSwimGoal(this.boss.homeCenter(), this.profile().cruise * 1.6);
                return true;
            }
        }
        return false;
    }

    private void checkPhase(ServerWorld world) {
        int ph = this.boss.phase();
        if (ph > this.lastPhase) {
            this.lastPhase = ph;
            this.playSpecial(world);
            world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE, SoundCategory.HOSTILE, 4.0F, 0.6F);
            this.onPhase(world, ph);
        } else if (ph < this.lastPhase && this.getHealth() >= this.getMaxHealth() * 0.99F) {
            this.lastPhase = ph;
        }
    }

    protected <T extends MobEntity> void summon(ServerWorld world, EntityType<T> type, int count, double radius) {
        for (int i = 0; i < count; i++) {
            T e = type.create(world, SpawnReason.MOB_SUMMONED);
            if (e == null) continue;
            double a = this.random.nextDouble() * Math.PI * 2;
            Vec3d p = this.getEntityPos().add(Math.cos(a) * radius, this.getHeight() * 0.5 + this.random.nextDouble() * 2, Math.sin(a) * radius);
            e.refreshPositionAndAngles(p.x, p.y, p.z, this.random.nextFloat() * 360F, 0F);
            e.initialize(world, world.getLocalDifficulty(BlockPos.ofFloored(p)), SpawnReason.MOB_SUMMONED, null);
            LivingEntity t = this.getTarget();
            if (t != null) e.setTarget(t);
            world.spawnEntity(e);
            world.spawnParticles(ParticleTypes.BUBBLE_POP, p.x, p.y, p.z, 20, 0.5, 0.5, 0.5, 0.05);
        }
    }

    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        if (this.isDormant()) {
            if (source.getAttacker() instanceof PlayerEntity) this.boss.beginAwaken(world);
            if (!source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        }
        return super.damage(world, source, amount);
    }

    @Override
    public boolean isInvulnerableTo(ServerWorld world, DamageSource source) {
        return source.isIn(DamageTypeTags.IS_DROWNING) || source.isIn(DamageTypeTags.IS_FALL)
                || source.isOf(DamageTypes.IN_WALL) || source.isOf(DamageTypes.CRAMMING)
                || super.isInvulnerableTo(world, source);
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        this.boss.startTracking(player);
    }

    @Override
    public void onStoppedTrackingBy(ServerPlayerEntity player) {
        super.onStoppedTrackingBy(player);
        this.boss.stopTracking(player);
    }

    @Override
    public void onDeath(DamageSource source) {
        super.onDeath(source);
        if (this.getEntityWorld() instanceof ServerWorld sw) this.boss.onDeath(sw);
    }

    @Override
    public boolean cannotDespawn() {
        return true;
    }

    @Nullable
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, @Nullable EntityData entityData) {
        EntityData d = super.initialize(world, difficulty, spawnReason, entityData);
        this.setPersistent();
        this.boss.setHome(this.getBlockPos());
        return d;
    }

    @Override
    protected void writeCustomData(WriteView view) {
        super.writeCustomData(view);
        this.boss.write(view);
    }

    @Override
    protected void readCustomData(ReadView view) {
        super.readCustomData(view);
        this.boss.read(view);
    }

    @Override
    public int getMaxAir() {
        return 6000;
    }
}
