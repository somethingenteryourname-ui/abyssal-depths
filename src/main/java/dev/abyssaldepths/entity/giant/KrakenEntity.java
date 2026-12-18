package dev.abyssaldepths.entity.giant;

import dev.abyssaldepths.entity.AbyssCreature;
import dev.abyssaldepths.entity.Profile;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Kraken: a giant squid of the abyss. It hangs back at tentacle range, lashes
 * and drags its prey in, slams anything that gets close and clouds the water
 * with ink.
 */
public class KrakenEntity extends AbyssCreature {
    private static final Profile PROFILE = Profile.of().band(-480, -110).speed(0.1, 0.28).agility(0.06, 4.0F)
            .hunts(Profile.Hunt.PLAYERS, 36.0).bite(7.0, 45).wander(24, 10).lookahead(5.0).special(40);

    protected int inkCooldown = 120;
    protected int slamCooldown = 60;

    public KrakenEntity(EntityType<? extends KrakenEntity> type, World world) {
        super(type, world);
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 420.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.4)
                .add(EntityAttributes.ATTACK_DAMAGE, 10.0)
                .add(EntityAttributes.ARMOR, 12.0)
                .add(EntityAttributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(EntityAttributes.FOLLOW_RANGE, 40.0);
    }

    @Override
    protected int getExperienceToDrop(ServerWorld world) {
        return 80;
    }

    @Override
    public double visualRadius() {
        return 10.0;
    }

    @Override
    protected float maxSwimPitch() {
        return 25.0F;
    }

    protected double holdDistance() {
        return 9.0;
    }

    protected int inkInterval() {
        return 300;
    }

    @Override
    protected void brainTick(ServerWorld world) {
        if (this.inkCooldown > 0) this.inkCooldown--;
        if (this.slamCooldown > 0) this.slamCooldown--;
        LivingEntity target = this.getTarget();
        if (target == null || !this.isValidPrey(target)) {
            this.setTarget(null);
            if (this.age % 20 == 0) {
                PlayerEntity p = world.getClosestPlayer(this.getX(), this.getY(), this.getZ(), this.profile().huntRange,
                        e -> e instanceof LivingEntity le && this.isValidPrey(le) && this.canSee(le));
                if (p != null) this.setTarget(p);
            }
            if (this.getTarget() == null) {
                this.wanderTick(world);
                return;
            }
            target = this.getTarget();
        }
        Vec3d me = this.getEntityPos().add(0.0, this.getHeight() * 0.5, 0.0);
        Vec3d tp = target.getEntityPos().add(0.0, target.getHeight() * 0.5, 0.0);
        Vec3d toT = tp.subtract(me);
        double dist = toT.length();
        // keep at tentacle range, drifting around the target
        Vec3d dir = dist > 0.01 ? toT.multiply(1.0 / dist) : new Vec3d(1, 0, 0);
        Vec3d hold = tp.subtract(dir.multiply(this.holdDistance())).add(Math.sin(this.age * 0.02) * 3.0, 1.5, Math.cos(this.age * 0.02) * 3.0);
        this.setSwimGoal(hold, dist > this.holdDistance() + 6 ? this.profile().chase : this.profile().cruise);
        this.faceVelocity(dir.multiply(0.1), 6.0F);

        if (dist < 6.5 && this.slamCooldown <= 0) {
            this.slam(world);
        } else if (dist < 13.0 && this.attackCooldown <= 0) {
            this.lash(world, target, dir);
        } else if (dist < 18.0 && this.inkCooldown <= 0) {
            this.ink(world);
        }
    }

    protected void lash(ServerWorld world, LivingEntity target, Vec3d dir) {
        this.attackCooldown = this.profile().biteCooldown;
        world.sendEntityStatus(this, STATUS_BITE);
        this.playSound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 2.0F, 0.5F);
        if (target.damage(world, world.getDamageSources().mobAttack(this), (float) this.getAttributeValue(EntityAttributes.ATTACK_DAMAGE))) {
            Vec3d pull = dir.multiply(-0.95);
            target.addVelocity(pull.x, pull.y + 0.1, pull.z);
            target.knockedBack = true;
            target.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 40, 1), this);
        }
    }

    protected void slam(ServerWorld world) {
        this.slamCooldown = 120;
        this.playSpecial(world);
        this.playSound(SoundEvents.ENTITY_WARDEN_ATTACK_IMPACT, 3.0F, 0.6F);
        world.spawnParticles(ParticleTypes.EXPLOSION, this.getX(), this.getY() + this.getHeight() * 0.5, this.getZ(), 4, 2.0, 1.0, 2.0, 0.0);
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, this.getBoundingBox().expand(7.0), e -> e != this && e.isAlive() && !(e instanceof KrakenEntity))) {
            if (e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) continue;
            Vec3d out = e.getEntityPos().subtract(this.getEntityPos());
            out = out.lengthSquared() > 0.01 ? out.normalize() : new Vec3d(0, 1, 0);
            if (e.damage(world, world.getDamageSources().mobAttack(this), 12.0F)) {
                e.addVelocity(out.x * 1.6, 0.5, out.z * 1.6);
                e.knockedBack = true;
            }
        }
    }

    protected void ink(ServerWorld world) {
        this.inkCooldown = this.inkInterval();
        this.playSpecial(world);
        this.playSound(SoundEvents.ENTITY_SQUID_SQUIRT, 3.0F, 0.5F);
        world.spawnParticles(ParticleTypes.SQUID_INK, this.getX(), this.getY() + this.getHeight() * 0.4, this.getZ(), 300, 4.0, 3.0, 4.0, 0.2);
        for (ServerPlayerEntity p : world.getPlayers(p -> p.squaredDistanceTo(this) < 18 * 18 && !p.isCreative() && !p.isSpectator())) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 100, 0), this);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 160, 0), this);
        }
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_SQUID_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_SQUID_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_ELDER_GUARDIAN_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 3.0F;
    }

    @Override
    public float getSoundPitch() {
        return 0.45F;
    }

    @Override
    public int getMaxAir() {
        return 1200;
    }
}
