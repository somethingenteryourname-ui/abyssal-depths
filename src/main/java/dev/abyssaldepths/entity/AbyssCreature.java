package dev.abyssaldepths.entity;

import net.minecraft.block.BlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.control.LookControl;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.SwimNavigation;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.WaterCreatureEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Base for every Abyssal Depths sea creature.
 *
 * Movement is steering, not path finding: the brain picks a point (a wander
 * spot, a school mate, a prey, a place to flee to) and every tick the velocity
 * is bent toward it, with a cheap look-ahead that turns away from rock and
 * keeps the creature under the surface. This works the same for a 0.3 block
 * lanternfish and a 30 block leviathan.
 */
public abstract class AbyssCreature extends WaterCreatureEntity {
    public static final byte STATUS_BITE = 70;
    public static final byte STATUS_SPECIAL = 71;

    private static final TrackedData<Integer> VARIANT = DataTracker.registerData(AbyssCreature.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> DORMANT = DataTracker.registerData(AbyssCreature.class, TrackedDataHandlerRegistry.BOOLEAN);

    // ---- server-side steering
    @Nullable protected Vec3d swimGoal;
    protected double swimSpeed;
    protected int goalTimer;
    protected int attackCooldown;
    @Nullable protected Vec3d avoidDir;
    protected int avoidTimer;
    @Nullable protected LivingEntity threat;
    protected int threatTimer;
    protected int pulseTimer;

    // ---- client-side animation
    public int biteTicks;
    public int specialTicks;
    private float swimAmount, lastSwimAmount;
    private float sleepAmount, lastSleepAmount;

    protected AbyssCreature(EntityType<? extends AbyssCreature> type, World world) {
        super(type, world);
        this.moveControl = new MoveControl(this) {
            @Override
            public void tick() {
            }
        };
        this.lookControl = new LookControl(this) {
            @Override
            public void tick() {
            }
        };
    }

    /** Depth band, speeds and behaviour. */
    public abstract Profile profile();

    public static final int BITE_LENGTH = 10;

    // ------------------------------------------------------------------ data

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(VARIANT, 0);
        builder.add(DORMANT, false);
    }

    public int getVariant() {
        return this.dataTracker.get(VARIANT);
    }

    public void setVariant(int v) {
        this.dataTracker.set(VARIANT, v);
    }

    public boolean isDormant() {
        return this.dataTracker.get(DORMANT);
    }

    public void setDormant(boolean dormant) {
        this.dataTracker.set(DORMANT, dormant);
    }

    protected int variantCount() {
        return 1;
    }

    @Override
    protected void writeCustomData(WriteView view) {
        super.writeCustomData(view);
        view.putInt("Variant", this.getVariant());
        view.putBoolean("Dormant", this.isDormant());
    }

    @Override
    protected void readCustomData(ReadView view) {
        super.readCustomData(view);
        this.setVariant(view.getInt("Variant", 0));
        this.setDormant(view.getBoolean("Dormant", false));
    }

    @Nullable
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason, @Nullable EntityData entityData) {
        if (this.variantCount() > 1) {
            this.setVariant(this.random.nextInt(this.variantCount()));
        }
        this.setAir(this.getMaxAir());
        this.setPitch(0.0F);
        return super.initialize(world, difficulty, spawnReason, entityData);
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        return new SwimNavigation(this, world);
    }

    // ------------------------------------------------------------------ movement

    @Override
    public void travel(Vec3d movementInput) {
        if (this.isTouchingWater()) {
            Vec3d v = this.getVelocity();
            if (this.profile().kind == Profile.Kind.BENTHIC) {
                if (!this.isOnGround()) {
                    v = v.add(0.0, -0.025, 0.0);
                }
                this.move(MovementType.SELF, v);
                Vec3d after = this.getVelocity();
                this.setVelocity(after.x * 0.82, after.y * 0.9, after.z * 0.82);
            } else {
                this.move(MovementType.SELF, v);
                this.setVelocity(this.getVelocity().multiply(this.profile().drag));
            }
        } else {
            super.travel(movementInput);
        }
    }

    @Override
    public void tickMovement() {
        if (!this.isTouchingWater() && this.isOnGround() && this.verticalCollision && this.getWidth() < 2.0F) {
            this.setVelocity(this.getVelocity().add((this.random.nextFloat() * 2.0F - 1.0F) * 0.05F, 0.35F, (this.random.nextFloat() * 2.0F - 1.0F) * 0.05F));
            this.setOnGround(false);
            this.velocityDirty = true;
            this.playSound(this.getFlopSound(), this.getSoundVolume(), this.getSoundPitch());
        }
        super.tickMovement();
    }

    protected SoundEvent getFlopSound() {
        return SoundEvents.ENTITY_COD_FLOP;
    }

    @Override
    public boolean isPushedByFluids() {
        return false;
    }

    @Override
    public int getMaxLookPitchChange() {
        return 180;
    }

    public boolean isWaterAt(BlockPos pos) {
        World w = this.getEntityWorld();
        BlockState state = w.getBlockState(pos);
        return w.getFluidState(pos).isIn(FluidTags.WATER) && state.getCollisionShape(w, pos).isEmpty();
    }

    /** Is there open water for our whole body at this point? */
    public boolean isOpenWater(Vec3d p) {
        double r = Math.max(0.3, this.getWidth() * 0.5);
        double h = this.getHeight();
        if (!this.isWaterAt(BlockPos.ofFloored(p.x, p.y + h * 0.5, p.z))) return false;
        if (r < 0.75) return true;
        return this.isWaterAt(BlockPos.ofFloored(p.x + r, p.y + h * 0.5, p.z))
                && this.isWaterAt(BlockPos.ofFloored(p.x - r, p.y + h * 0.5, p.z))
                && this.isWaterAt(BlockPos.ofFloored(p.x, p.y + h * 0.5, p.z + r))
                && this.isWaterAt(BlockPos.ofFloored(p.x, p.y + h * 0.5, p.z - r))
                && this.isWaterAt(BlockPos.ofFloored(p.x, p.y + h + 0.2, p.z))
                && this.isWaterAt(BlockPos.ofFloored(p.x, p.y - 0.2, p.z));
    }

    public void setSwimGoal(@Nullable Vec3d goal, double speed) {
        this.swimGoal = goal;
        this.swimSpeed = speed;
    }

    /** Steering toward swimGoal, with obstacle avoidance and surface keeping. */
    protected void steer() {
        if (!this.isTouchingWater() || this.isDormant()) {
            return;
        }
        Profile pr = this.profile();
        Vec3d pos = this.getEntityPos().add(0.0, this.getHeight() * 0.5, 0.0);
        Vec3d vel = this.getVelocity();
        Vec3d desired = Vec3d.ZERO;
        if (this.swimGoal != null) {
            Vec3d to = this.swimGoal.subtract(pos);
            double dist = to.length();
            if (dist > 0.05) {
                Vec3d dir = to.multiply(1.0 / dist);
                if (pr.kind == Profile.Kind.BENTHIC) {
                    dir = new Vec3d(dir.x, 0.0, dir.z);
                    double l = dir.length();
                    dir = l > 1e-4 ? dir.multiply(1.0 / l) : Vec3d.ZERO;
                }
                dir = this.avoid(dir, pos);
                double speed = this.swimSpeed * Math.min(1.0, dist / 2.0 + 0.25);
                desired = dir.multiply(speed);
            }
        }
        // stay under the surface (and off the very bottom of the world)
        BlockPos above = BlockPos.ofFloored(pos.x, pos.y + this.getHeight() * 0.5 + 0.8, pos.z);
        if (!this.isWaterAt(above) && desired.y > -0.02) {
            desired = new Vec3d(desired.x, -0.04, desired.z);
        }
        double a = pr.agility;
        Vec3d nv = vel.add(desired.subtract(vel).multiply(a));
        if (pr.kind == Profile.Kind.BENTHIC) {
            nv = new Vec3d(nv.x, vel.y, nv.z);
        }
        this.setVelocity(nv);
        this.faceVelocity(nv, pr.turnRate);
    }

    protected void faceVelocity(Vec3d v, float turnRate) {
        double h = v.horizontalLength();
        if (h > 0.004) {
            float yaw = (float) (MathHelper.atan2(-v.x, v.z) * MathHelper.DEGREES_PER_RADIAN);
            float ny = MathHelper.stepUnwrappedAngleTowards(this.getYaw(), yaw, turnRate);
            this.setYaw(ny);
            this.bodyYaw = ny;
            this.headYaw = ny;
        }
        if (this.profile().kind != Profile.Kind.BENTHIC && this.profile().kind != Profile.Kind.DRIFTER) {
            float targetPitch = v.lengthSquared() > 1.0E-4 ? (float) (-MathHelper.atan2(v.y, Math.max(h, 1.0E-4)) * MathHelper.DEGREES_PER_RADIAN) : 0.0F;
            targetPitch = MathHelper.clamp(targetPitch, -this.maxSwimPitch(), this.maxSwimPitch());
            this.setPitch(MathHelper.stepTowards(this.getPitch(), targetPitch, 4.0F));
        } else {
            this.setPitch(MathHelper.stepTowards(this.getPitch(), 0.0F, 4.0F));
        }
    }

    protected float maxSwimPitch() {
        return 55.0F;
    }

    private Vec3d avoid(Vec3d dir, Vec3d pos) {
        if (this.avoidTimer > 0 && this.avoidDir != null) {
            this.avoidTimer--;
            return this.avoidDir;
        }
        double look = this.profile().lookahead + this.getWidth() * 0.6;
        if (this.isOpenWater(pos.add(dir.multiply(look)).subtract(0, this.getHeight() * 0.5, 0))) {
            this.avoidDir = null;
            return dir;
        }
        // try turning left/right, then up/down, then back
        double yaw = Math.atan2(dir.z, dir.x);
        double[][] tries = {{0.7, 0}, {-0.7, 0}, {0, 0.6}, {1.4, 0}, {-1.4, 0}, {0, -0.6}, {2.4, 0.3}, {-2.4, 0.3}, {Math.PI, 0}};
        int start = this.random.nextBoolean() ? 0 : 1;
        for (int k = 0; k < tries.length; k++) {
            double[] t = tries[(k == 0 || k == 1) ? (k + start) % 2 : k];
            double ny = yaw + t[0];
            double horiz = Math.sqrt(Math.max(0.0, 1.0 - t[1] * t[1]));
            Vec3d d = new Vec3d(Math.cos(ny) * horiz, t[1], Math.sin(ny) * horiz);
            if (this.isOpenWater(pos.add(d.multiply(look)).subtract(0, this.getHeight() * 0.5, 0))) {
                this.avoidDir = d;
                this.avoidTimer = 6;
                return d;
            }
        }
        this.avoidDir = new Vec3d(0, 0.5, 0);
        this.avoidTimer = 4;
        return this.avoidDir;
    }

    // ------------------------------------------------------------------ brain

    @Override
    protected void mobTick(ServerWorld world) {
        super.mobTick(world);
        if (this.attackCooldown > 0) this.attackCooldown--;
        if (this.goalTimer > 0) this.goalTimer--;
        if (this.isDormant()) {
            this.setVelocity(this.getVelocity().multiply(0.5));
            this.dormantTick(world);
            return;
        }
        if (this.isTouchingWater()) {
            this.brainTick(world);
            this.steer();
        }
    }

    /** Called while dormant (bosses). */
    protected void dormantTick(ServerWorld world) {
    }

    /** Default life: hunt, flee, school or wander. Giants and bosses override. */
    protected void brainTick(ServerWorld world) {
        Profile pr = this.profile();
        if (pr.kind == Profile.Kind.DRIFTER) {
            this.drift(world);
            return;
        }
        if (this.threatTimer > 0) {
            this.threatTimer--;
            if (this.threat != null && this.threat.isAlive()) {
                Vec3d away = this.getEntityPos().subtract(this.threat.getEntityPos());
                if (away.lengthSquared() < 1.0E-4) away = new Vec3d(this.random.nextDouble() - 0.5, 0.2, this.random.nextDouble() - 0.5);
                this.setSwimGoal(this.getEntityPos().add(away.normalize().multiply(8.0)), pr.chase);
                return;
            }
        }
        if (pr.shy && this.age % 10 == 0) {
            PlayerEntity p = world.getClosestPlayer(this.getX(), this.getY(), this.getZ(), 6.0,
                    e -> e instanceof PlayerEntity pl && !pl.isSpectator() && !pl.isCreative());
            if (p != null) {
                this.threat = p;
                this.threatTimer = 40;
                return;
            }
        }
        if (pr.hunt != Profile.Hunt.NONE && this.huntTick(world)) {
            return;
        }
        if (pr.kind == Profile.Kind.SCHOOL && this.schoolTick(world)) {
            return;
        }
        this.wanderTick(world);
    }

    protected boolean isValidPrey(LivingEntity e) {
        if (e == this || !e.isAlive() || !e.isTouchingWater()) return false;
        if (e instanceof PlayerEntity pl) {
            return !pl.isSpectator() && !pl.isCreative() && world().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL;
        }
        return this.profile().hunt == Profile.Hunt.PLAYERS_AND_FISH && e instanceof FishEntity;
    }

    private World world() {
        return this.getEntityWorld();
    }

    protected boolean huntTick(ServerWorld world) {
        Profile pr = this.profile();
        LivingEntity target = this.getTarget();
        if (target != null && (!this.isValidPrey(target) || this.squaredDistanceTo(target) > pr.huntRange * pr.huntRange * 2.25)) {
            this.setTarget(null);
            target = null;
        }
        if (target == null && this.age % 20 == this.getId() % 20) {
            PlayerEntity p = world.getClosestPlayer(this.getX(), this.getY(), this.getZ(), pr.huntRange,
                    e -> e instanceof LivingEntity le && this.isValidPrey(le) && this.canSee(le));
            if (p != null) {
                target = p;
            } else if (pr.hunt == Profile.Hunt.PLAYERS_AND_FISH) {
                List<FishEntity> fish = world.getEntitiesByClass(FishEntity.class, this.getBoundingBox().expand(pr.huntRange * 0.6), this::isValidPrey);
                if (!fish.isEmpty()) target = fish.get(this.random.nextInt(fish.size()));
            }
            if (target != null) this.setTarget(target);
        }
        if (target == null) return false;
        Vec3d aim = target.getEntityPos().add(0.0, target.getHeight() * 0.5, 0.0);
        this.setSwimGoal(aim, pr.chase);
        double reach = this.getWidth() * 0.5 + target.getWidth() * 0.5 + pr.reach;
        if (this.attackCooldown <= 0 && this.squaredDistanceTo(aim.x, aim.y - this.getHeight() * 0.5, aim.z) < reach * reach) {
            this.bite(world, target);
        }
        return true;
    }

    protected void bite(ServerWorld world, LivingEntity target) {
        this.attackCooldown = this.profile().biteCooldown;
        world.sendEntityStatus(this, STATUS_BITE);
        this.tryAttack(world, target);
        this.playSound(this.getBiteSound(), 1.0F, 0.9F + this.random.nextFloat() * 0.2F);
    }

    protected SoundEvent getBiteSound() {
        return SoundEvents.ENTITY_DOLPHIN_ATTACK;
    }

    protected boolean schoolTick(ServerWorld world) {
        if (this.age % 5 != 0 && this.swimGoal != null) return true;
        List<? extends AbyssCreature> mates = world.getEntitiesByClass(this.getClass(), this.getBoundingBox().expand(10.0), e -> e != this && e.isAlive());
        AbyssCreature leader = null;
        for (AbyssCreature m : mates) {
            if (m.getId() < this.getId() && (leader == null || m.getId() < leader.getId())) leader = m;
        }
        if (leader == null) return false;
        // each fish keeps its own spot around the leader
        int id = this.getId();
        double ox = ((id * 37) % 7 - 3) * 0.45, oy = ((id * 53) % 5 - 2) * 0.35, oz = ((id * 71) % 7 - 3) * 0.45;
        Vec3d spot = leader.getEntityPos().add(ox, leader.getHeight() * 0.5 + oy, oz).add(leader.getVelocity().multiply(4.0));
        this.setSwimGoal(spot, Math.max(this.profile().cruise, leader.getVelocity().length() * 1.2));
        return true;
    }

    protected void wanderTick(ServerWorld world) {
        Profile pr = this.profile();
        Vec3d pos = this.getEntityPos();
        boolean reached = this.swimGoal == null || this.swimGoal.squaredDistanceTo(pos.add(0, this.getHeight() * 0.5, 0)) < 2.5;
        if (!reached && this.goalTimer > 0) return;
        Vec3d pick = this.pickWanderSpot(world, pr.wanderXZ, pr.wanderY);
        this.setSwimGoal(pick, pr.cruise * (0.7 + this.random.nextDouble() * 0.5));
        this.goalTimer = 60 + this.random.nextInt(80);
    }

    @Nullable
    protected Vec3d pickWanderSpot(ServerWorld world, double xz, double dy) {
        Profile pr = this.profile();
        Vec3d pos = this.getEntityPos();
        for (int i = 0; i < 10; i++) {
            double x = pos.x + (this.random.nextDouble() * 2 - 1) * xz;
            double z = pos.z + (this.random.nextDouble() * 2 - 1) * xz;
            double y = pos.y + (this.random.nextDouble() * 2 - 1) * dy;
            // drift back toward the preferred band
            if (pos.y > pr.maxY) y = pos.y - this.random.nextDouble() * dy * 1.5;
            if (pos.y < pr.minY) y = pos.y + this.random.nextDouble() * dy * 1.5;
            if (pr.kind == Profile.Kind.BENTHIC) y = pos.y;
            Vec3d p = new Vec3d(x, y, z);
            if (this.isOpenWater(p)) return p.add(0, this.getHeight() * 0.5, 0);
        }
        return null;
    }

    /** Jellyfish: drift, and pulse upward every couple of seconds. */
    protected void drift(ServerWorld world) {
        Profile pr = this.profile();
        if (--this.pulseTimer <= 0) {
            this.pulseTimer = 40 + this.random.nextInt(30);
            double up = this.getY() > pr.maxY ? -0.02 : this.getY() < pr.minY ? 0.12 : 0.07;
            BlockPos above = BlockPos.ofFloored(this.getX(), this.getY() + this.getHeight() + 1.0, this.getZ());
            if (!this.isWaterAt(above)) up = -0.03;
            this.addVelocity((this.random.nextDouble() - 0.5) * 0.06, up, (this.random.nextDouble() - 0.5) * 0.06);
        } else {
            this.addVelocity(0.0, -0.0012, 0.0);
        }
        this.setPitch(0.0F);
    }

    // ------------------------------------------------------------------ hurt

    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        boolean hurt = super.damage(world, source, amount);
        if (hurt && source.getAttacker() instanceof LivingEntity attacker && attacker != this) {
            this.onHurtBy(world, attacker);
        }
        return hurt;
    }

    protected void onHurtBy(ServerWorld world, LivingEntity attacker) {
        if (this.profile().hunt != Profile.Hunt.NONE) {
            if (!(attacker instanceof PlayerEntity pl) || (!pl.isCreative() && !pl.isSpectator())) {
                this.setTarget(attacker);
            }
        } else {
            this.threat = attacker;
            this.threatTimer = 60;
        }
    }

    // ------------------------------------------------------------------ client animation

    @Override
    public void handleStatus(byte status) {
        if (status == STATUS_BITE) {
            this.biteTicks = BITE_LENGTH;
        } else if (status == STATUS_SPECIAL) {
            this.specialTicks = this.profile().specialLength;
        } else {
            super.handleStatus(status);
        }
    }

    /** Server: start the special animation on clients (ink, roar, slam...). */
    public void playSpecial(ServerWorld world) {
        world.sendEntityStatus(this, STATUS_SPECIAL);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.getEntityWorld().isClient()) {
            if (this.biteTicks > 0) this.biteTicks--;
            if (this.specialTicks > 0) this.specialTicks--;
            this.lastSwimAmount = this.swimAmount;
            double sp = Math.sqrt(this.squaredDistanceTo(this.lastX, this.lastY, this.lastZ));
            float target = (float) MathHelper.clamp(sp / Math.max(0.05, this.profile().cruise * 1.6), 0.0, 1.0);
            this.swimAmount += (target - this.swimAmount) * 0.2F;
            this.lastSleepAmount = this.sleepAmount;
            this.sleepAmount += ((this.isDormant() ? 1.0F : 0.0F) - this.sleepAmount) * 0.1F;
        }
    }

    public float getSwimAmount(float tickDelta) {
        return MathHelper.lerp(tickDelta, this.lastSwimAmount, this.swimAmount);
    }

    public float getSleepAmount(float tickDelta) {
        return MathHelper.lerp(tickDelta, this.lastSleepAmount, this.sleepAmount);
    }

    public float getBiteProgress(float tickDelta) {
        if (this.biteTicks <= 0) return 0.0F;
        return MathHelper.clamp(1.0F - (this.biteTicks - tickDelta) / BITE_LENGTH, 0.0F, 1.0F);
    }

    /** 0 -> 1 -> 0 envelope over the special animation. */
    public float getSpecialAmount(float tickDelta) {
        if (this.specialTicks <= 0) return 0.0F;
        float len = this.profile().specialLength;
        float t = MathHelper.clamp(1.0F - (this.specialTicks - tickDelta) / len, 0.0F, 1.0F);
        return MathHelper.sin(t * (float) Math.PI);
    }

    /** Extra margin for render culling, for creatures drawn bigger than their hit box. */
    public double visualRadius() {
        return 1.0;
    }

    /**
     * Sea creatures never suffocate by brushing a wall (the big ones are wider
     * than the trenches they swim through) or get crushed by their own school.
     */
    @Override
    public boolean isInvulnerableTo(ServerWorld world, DamageSource source) {
        return source.isOf(DamageTypes.IN_WALL) || source.isOf(DamageTypes.CRAMMING) || super.isInvulnerableTo(world, source);
    }

    public static boolean isPlayerTarget(Entity e) {
        return e instanceof PlayerEntity p && !p.isSpectator() && !p.isCreative();
    }

    protected Box around(double r) {
        return this.getBoundingBox().expand(r);
    }
}
