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
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Leviathan: a 30+ block sea serpent of the trenches. Its body follows the
 * path of its head; the body crushes anything it sweeps through, the head
 * charges and bites, and its roar darkens the water.
 */
public class LeviathanEntity extends AbyssCreature {
    private static final Profile PROFILE = Profile.of().band(-505, -250).speed(0.26, 0.6).agility(0.05, 3.5F)
            .hunts(Profile.Hunt.PLAYERS, 48.0).bite(2.5, 30).wander(44, 12).lookahead(6.0).special(50);

    public static final double SEGMENT_SPACING = 2.15;

    private final BodyTrail trail;
    protected int roarCooldown = 200;
    protected int chargeTimer;
    protected float orbit;

    public LeviathanEntity(EntityType<? extends LeviathanEntity> type, World world) {
        super(type, world);
        this.trail = new BodyTrail(0.7, this.segmentCount() * SEGMENT_SPACING + 8.0);
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 650.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.6)
                .add(EntityAttributes.ATTACK_DAMAGE, 20.0)
                .add(EntityAttributes.ARMOR, 16.0)
                .add(EntityAttributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(EntityAttributes.FOLLOW_RANGE, 56.0);
    }

    @Override
    protected int getExperienceToDrop(ServerWorld world) {
        return 120;
    }

    /** Body segments behind the head (the tail is drawn after the last one). */
    public int segmentCount() {
        return 14;
    }

    public double segmentScale() {
        return 1.0;
    }

    public BodyTrail trail() {
        return this.trail;
    }

    @Override
    public double visualRadius() {
        return this.segmentCount() * SEGMENT_SPACING * this.segmentScale() + 6.0;
    }

    public List<double[]> segments(Vec3d head) {
        return this.trail.sample(head, this.segmentCount() + 1, SEGMENT_SPACING * this.segmentScale(), 2.4 * this.segmentScale());
    }

    @Override
    public void tick() {
        super.tick();
        this.trail.update(this.getEntityPos(), this.getYaw());
    }

    @Override
    protected float maxSwimPitch() {
        return 40.0F;
    }

    protected int roarInterval() {
        return 420;
    }

    protected float speedBoost() {
        return 1.0F;
    }

    @Override
    protected void brainTick(ServerWorld world) {
        if (this.roarCooldown > 0) this.roarCooldown--;
        if (this.age % 5 == 0) this.bodyHits(world);
        LivingEntity target = this.getTarget();
        if (target == null || !this.isValidPrey(target)) {
            this.setTarget(null);
            if (this.age % 20 == 0) {
                PlayerEntity p = world.getClosestPlayer(this.getX(), this.getY(), this.getZ(), this.profile().huntRange,
                        e -> e instanceof LivingEntity le && this.isValidPrey(le));
                if (p != null) {
                    this.setTarget(p);
                    this.orbit = this.random.nextFloat() * 12.5F;   // start the coil anywhere between wide and tight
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
        if (this.roarCooldown <= 0 && dist < 40.0) {
            this.roar(world);
        }
        if (this.chargeTimer > 0) {
            this.chargeTimer--;
            // lead a far target, go straight for a close one
            Vec3d aim = dist > 12.0 ? tp.add(target.getVelocity().multiply(5.0)) : tp;
            this.setSwimGoal(aim, this.profile().chase * 1.35 * this.speedBoost());
            double reach = this.getWidth() * 0.5 + target.getWidth() * 0.5 + this.profile().reach;
            if (this.attackCooldown <= 0 && dist < reach + 2.0) {
                this.bite(world, target);
                Vec3d push = tp.subtract(me).normalize();
                target.addVelocity(push.x * 1.4, 0.5, push.z * 1.4);
                target.knockedBack = true;
                this.chargeTimer = 0;
            }
        } else {
            // coil around the prey; the coil keeps tightening until the body sweeps
            // right over it, then opens up again
            this.orbit += 0.035F * this.speedBoost();
            double r = 0.5 + 15.5 * (0.5 + 0.5 * Math.cos(this.orbit * 0.5));
            Vec3d spot = tp.add(Math.cos(this.orbit) * r, Math.sin(this.orbit * 0.6) * 4.0 * (r / 16.0), Math.sin(this.orbit) * r);
            this.setSwimGoal(spot, this.profile().cruise * 1.5 * this.speedBoost());
            // the head snaps at anything it passes close to
            double reach = this.getWidth() * 0.5 + target.getWidth() * 0.5 + this.profile().reach;
            if (this.attackCooldown <= 0 && dist < reach + 1.0) this.bite(world, target);
            if (this.random.nextInt(100) == 0) {
                this.chargeTimer = 70;
                this.playSound(SoundEvents.ENTITY_ELDER_GUARDIAN_AMBIENT, 4.0F, 0.4F);
            }
        }
    }

    /** Anything touching the serpent's body gets crushed and shoved aside. */
    protected void bodyHits(ServerWorld world) {
        List<double[]> segs = this.segments(this.getEntityPos());
        if (segs.isEmpty()) return;
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (double[] s : segs) {
            minX = Math.min(minX, s[0]); minY = Math.min(minY, s[1]); minZ = Math.min(minZ, s[2]);
            maxX = Math.max(maxX, s[0]); maxY = Math.max(maxY, s[1]); maxZ = Math.max(maxZ, s[2]);
        }
        double rad = 2.2 * this.segmentScale();
        Box box = new Box(minX - rad, minY - rad, minZ - rad, maxX + rad, maxY + rad + this.getHeight(), maxZ + rad);
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, box, e -> e != this && e.isAlive() && !(e instanceof LeviathanEntity))) {
            if (e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) continue;
            Vec3d ep = e.getEntityPos().add(0.0, e.getHeight() * 0.5, 0.0);
            for (double[] s : segs) {
                Vec3d sp = new Vec3d(s[0], s[1] + this.getHeight() * 0.5, s[2]);
                if (sp.squaredDistanceTo(ep) < rad * rad) {
                    if (e.damage(world, world.getDamageSources().mobAttack(this), 6.0F)) {
                        Vec3d out = ep.subtract(sp);
                        out = out.lengthSquared() > 0.01 ? out.normalize() : new Vec3d(0, 1, 0);
                        e.addVelocity(out.x * 1.1, 0.3 + out.y * 0.5, out.z * 1.1);
                        e.knockedBack = true;
                    }
                    break;
                }
            }
        }
    }

    protected void roar(ServerWorld world) {
        this.roarCooldown = this.roarInterval();
        this.playSpecial(world);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENTITY_WARDEN_ROAR, SoundCategory.HOSTILE, 6.0F, 0.5F);
        world.spawnParticles(ParticleTypes.SONIC_BOOM, this.getX(), this.getY() + this.getHeight() * 0.5, this.getZ(), 3, 1.0, 1.0, 1.0, 0.0);
        for (ServerPlayerEntity p : world.getPlayers(p -> p.squaredDistanceTo(this) < 40 * 40 && !p.isCreative() && !p.isSpectator())) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 200, 0), this);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 100, 1), this);
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.MINING_FATIGUE, 200, 1), this);
        }
    }

    @Override
    protected SoundEvent getBiteSound() {
        return SoundEvents.ENTITY_WARDEN_ATTACK_IMPACT;
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_ELDER_GUARDIAN_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_ELDER_GUARDIAN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_ENDER_DRAGON_GROWL;
    }

    @Override
    protected float getSoundVolume() {
        return 4.0F;
    }

    @Override
    public float getSoundPitch() {
        return 0.4F;
    }

    @Override
    public int getMaxAir() {
        return 1800;
    }
}
