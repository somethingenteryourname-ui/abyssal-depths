package dev.abyssaldepths.entity.giant;

import dev.abyssaldepths.entity.AbyssCreature;
import dev.abyssaldepths.entity.Profile;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Megalodon: a 10 block shark. It circles its prey, then charges in for a
 * crushing bite and swings away to circle again.
 */
public class MegalodonEntity extends AbyssCreature {
    private static final Profile PROFILE = Profile.of().band(-430, 40).speed(0.2, 0.5).agility(0.07, 6.0F)
            .hunts(Profile.Hunt.PLAYERS_AND_FISH, 40.0).bite(2.2, 24).wander(36, 10).lookahead(4.0).special(40);

    protected enum Phase { CIRCLE, CHARGE, RETREAT }

    protected Phase phase = Phase.CIRCLE;
    protected int phaseTimer;
    protected float orbitAngle;

    public MegalodonEntity(EntityType<? extends MegalodonEntity> type, World world) {
        super(type, world);
    }

    @Override
    protected int getExperienceToDrop(ServerWorld world) {
        return 60;
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 280.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.5)
                .add(EntityAttributes.ATTACK_DAMAGE, 14.0)
                .add(EntityAttributes.ATTACK_KNOCKBACK, 1.5)
                .add(EntityAttributes.ARMOR, 10.0)
                .add(EntityAttributes.KNOCKBACK_RESISTANCE, 0.9)
                .add(EntityAttributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    public double visualRadius() {
        return 6.0;
    }

    protected float speedBoost() {
        return 1.0F;
    }

    protected int circleTime() {
        return 70 + this.random.nextInt(60);
    }

    @Override
    protected void brainTick(ServerWorld world) {
        LivingEntity target = this.getTarget();
        if (target == null || !this.isValidPrey(target)) {
            // look for prey (players first), otherwise patrol
            this.setTarget(null);
            if (this.age % 20 == 0) {
                net.minecraft.entity.player.PlayerEntity p = world.getClosestPlayer(this.getX(), this.getY(), this.getZ(), this.profile().huntRange,
                        e -> e instanceof LivingEntity le && this.isValidPrey(le));
                if (p != null) {
                    this.setTarget(p);
                    this.phase = Phase.CIRCLE;
                    this.phaseTimer = this.circleTime();
                }
            }
            if (this.getTarget() == null) {
                this.wanderTick(world);
                return;
            }
            target = this.getTarget();
        }
        Vec3d tp = target.getEntityPos().add(0.0, target.getHeight() * 0.5, 0.0);
        Vec3d me = this.getEntityPos().add(0.0, this.getHeight() * 0.5, 0.0);
        double dist = me.distanceTo(tp);
        if (--this.phaseTimer <= 0) {
            switch (this.phase) {
                case CIRCLE -> {
                    this.phase = Phase.CHARGE;
                    this.phaseTimer = 50;
                    this.playSpecial(world);
                    this.playSound(SoundEvents.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 2.5F, 0.5F);
                }
                case CHARGE -> {
                    this.phase = Phase.RETREAT;
                    this.phaseTimer = 30;
                }
                case RETREAT -> {
                    this.phase = Phase.CIRCLE;
                    this.phaseTimer = this.circleTime();
                }
            }
        }
        switch (this.phase) {
            case CIRCLE -> {
                this.orbitAngle += 0.05F * this.speedBoost();
                double r = 13.0;
                Vec3d spot = tp.add(Math.cos(this.orbitAngle) * r, Math.sin(this.orbitAngle * 0.7) * 3.0, Math.sin(this.orbitAngle) * r);
                this.setSwimGoal(spot, this.profile().cruise * 1.6 * this.speedBoost());
            }
            case CHARGE -> {
                this.setSwimGoal(tp.add(target.getVelocity().multiply(6.0)), this.profile().chase * 1.4 * this.speedBoost());
                double reach = this.getWidth() * 0.5 + target.getWidth() * 0.5 + this.profile().reach;
                if (this.attackCooldown <= 0 && dist < reach + 1.5) {
                    this.bite(world, target);
                    Vec3d push = tp.subtract(me).normalize().multiply(1.3);
                    target.addVelocity(push.x, 0.4, push.z);
                    target.knockedBack = true;
                    world.spawnParticles(ParticleTypes.BUBBLE, tp.x, tp.y, tp.z, 30, 0.6, 0.6, 0.6, 0.2);
                    this.phase = Phase.RETREAT;
                    this.phaseTimer = 30;
                }
            }
            case RETREAT -> {
                Vec3d away = me.subtract(tp).normalize();
                this.setSwimGoal(me.add(away.multiply(10.0)).add(0, 2, 0), this.profile().chase);
            }
        }
    }

    @Override
    protected SoundEvent getBiteSound() {
        return SoundEvents.ENTITY_RAVAGER_ATTACK;
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_RAVAGER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_RAVAGER_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 2.5F;
    }

    @Override
    public int getMaxAir() {
        return 1200;
    }
}
