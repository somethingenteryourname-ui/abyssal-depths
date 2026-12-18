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
import dev.abyssaldepths.entity.Profile;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;

/**
 * Boss of the Sunken Citadel: a crowned, giant drowned king. Sweeps with his
 * trident, throws trident volleys, calls drowned soldiers and, when badly hurt,
 * slams the sea floor.
 */
public class DrownedWarlordEntity extends AbyssCreature implements AbyssBoss {
    private static final Profile PROFILE = Profile.of().band(-320, 60).speed(0.12, 0.3).agility(0.12, 10.0F)
            .hunts(Profile.Hunt.PLAYERS, 40.0).bite(2.6, 26).wander(10, 3).lookahead(2.0).special(30);

    private final BossBrain boss = new BossBrain(this, BossBar.Color.BLUE, 20.0, 40.0, SoundEvents.ENTITY_ELDER_GUARDIAN_CURSE);
    private int volleyCooldown = 80;
    private int summonCooldown = 200;
    private int slamCooldown = 120;

    public DrownedWarlordEntity(EntityType<? extends DrownedWarlordEntity> type, World world) {
        super(type, world);
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 450.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.4)
                .add(EntityAttributes.ATTACK_DAMAGE, 16.0)
                .add(EntityAttributes.ARMOR, 18.0)
                .add(EntityAttributes.ARMOR_TOUGHNESS, 6.0)
                .add(EntityAttributes.KNOCKBACK_RESISTANCE, 0.85)
                .add(EntityAttributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected int getExperienceToDrop(ServerWorld world) {
        return 350;
    }

    @Override
    public double visualRadius() {
        return 4.0;
    }

    @Override
    protected float maxSwimPitch() {
        return 12.0F;
    }

    @Override
    protected void brainTick(ServerWorld world) {
        if (!this.boss.tick(world)) return;
        this.checkPhase(world);
        if (this.leash()) return;
        if (this.volleyCooldown > 0) this.volleyCooldown--;
        if (this.summonCooldown > 0) this.summonCooldown--;
        if (this.slamCooldown > 0) this.slamCooldown--;
        LivingEntity target = this.getTarget();
        if (target == null || !this.isValidPrey(target)) {
            this.setTarget(null);
            PlayerEntity p = world.getClosestPlayer(this.getX(), this.getY(), this.getZ(), 40.0, e -> e instanceof LivingEntity le && this.isValidPrey(le));
            if (p == null) {
                this.wanderTick(world);
                return;
            }
            this.setTarget(p);
            target = p;
        }
        double dist = this.distanceTo(target);
        Vec3d tp = target.getEntityPos().add(0, target.getHeight() * 0.5, 0);
        this.setSwimGoal(tp, dist > 6 ? this.profile().chase : this.profile().cruise);
        Vec3d look = tp.subtract(this.getEntityPos());
        this.faceVelocity(new Vec3d(look.x, 0, look.z).normalize().multiply(0.1), 12.0F);

        if (this.boss.phase() >= 2 && dist < 8.0 && this.slamCooldown <= 0) {
            this.slam(world);
        } else if (dist < 5.5 && this.attackCooldown <= 0) {
            this.sweep(world);
        } else if (dist > 6.0 && dist < 30.0 && this.volleyCooldown <= 0) {
            this.volley(world, target);
        }
        if (this.boss.phase() >= 1 && this.summonCooldown <= 0) {
            this.summonCooldown = 420;
            int near = world.getEntitiesByClass(DrownedEntity.class, this.getBoundingBox().expand(32.0), e -> e.isAlive()).size();
            if (near < 6) this.callDrowned(world, 3);
        }
    }

    /** Wide trident sweep that hits everything in front of him. */
    private void sweep(ServerWorld world) {
        this.attackCooldown = this.profile().biteCooldown;
        world.sendEntityStatus(this, STATUS_BITE);
        this.playSound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 2.5F, 0.5F);
        Vec3d fwd = this.getRotationVector(0.0F, this.getYaw());
        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, this.getX() + fwd.x * 3, this.getY() + this.getHeight() * 0.45, this.getZ() + fwd.z * 3, 3, 1.0, 0.4, 1.0, 0.0);
        float dmg = (float) this.getAttributeValue(EntityAttributes.ATTACK_DAMAGE);
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, this.getBoundingBox().expand(5.0), e -> e != this && e.isAlive() && !(e instanceof DrownedEntity))) {
            if (e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) continue;
            Vec3d to = e.getEntityPos().subtract(this.getEntityPos());
            Vec3d flat = new Vec3d(to.x, 0, to.z);
            if (flat.lengthSquared() > 0.01 && flat.normalize().dotProduct(fwd) < 0.2) continue;
            if (e.damage(world, world.getDamageSources().mobAttack(this), dmg)) {
                Vec3d push = flat.lengthSquared() > 0.01 ? flat.normalize() : fwd;
                e.addVelocity(push.x * 1.3, 0.4, push.z * 1.3);
                e.knockedBack = true;
            }
        }
    }

    /** Throws a spread of tridents at the target. */
    private void volley(ServerWorld world, LivingEntity target) {
        int n = 3 + this.boss.phase();
        this.volleyCooldown = 110 - this.boss.phase() * 20;
        this.playSpecial(world);
        for (int i = 0; i < n; i++) {
            ItemStack stack = new ItemStack(Items.TRIDENT);
            TridentEntity t = new TridentEntity(world, this, stack);
            t.setPosition(this.getX(), this.getY() + this.getHeight() * 0.7, this.getZ());
            double spread = (i - (n - 1) / 2.0) * 2.2;
            Vec3d side = this.getRotationVector(0.0F, this.getYaw() + 90.0F);
            double dx = target.getX() + side.x * spread - t.getX();
            double dy = target.getBodyY(0.5) - t.getY();
            double dz = target.getZ() + side.z * spread - t.getZ();
            ProjectileEntity.spawnWithVelocity(t, world, stack, dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.05, dz, 1.9F, 2.0F);
        }
        this.playSound(SoundEvents.ENTITY_DROWNED_SHOOT, 2.5F, 0.6F);
    }

    /** Smashes the sea floor: a shockwave that hurts and throws everyone nearby. */
    private void slam(ServerWorld world) {
        this.slamCooldown = 160;
        this.playSpecial(world);
        world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.HOSTILE, 3.0F, 0.6F);
        for (int i = 0; i < 36; i++) {
            double a = i * Math.PI * 2 / 36;
            world.spawnParticles(ParticleTypes.EXPLOSION, this.getX() + Math.cos(a) * 5, this.getY() + 0.4, this.getZ() + Math.sin(a) * 5, 1, 0.1, 0.1, 0.1, 0.0);
        }
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, this.getBoundingBox().expand(8.0), e -> e != this && e.isAlive() && !(e instanceof DrownedEntity))) {
            if (e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) continue;
            Vec3d out = e.getEntityPos().subtract(this.getEntityPos());
            out = out.lengthSquared() > 0.01 ? out.normalize() : new Vec3d(0, 1, 0);
            if (e.damage(world, world.getDamageSources().mobAttack(this), 10.0F)) {
                e.addVelocity(out.x * 1.2, 0.9, out.z * 1.2);
                e.knockedBack = true;
                e.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 2), this);
            }
        }
    }

    private void callDrowned(ServerWorld world, int count) {
        world.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENTITY_EVOKER_PREPARE_SUMMON, SoundCategory.HOSTILE, 3.0F, 0.6F);
        for (int i = 0; i < count; i++) {
            DrownedEntity d = EntityType.DROWNED.create(world, SpawnReason.MOB_SUMMONED);
            if (d == null) continue;
            double a = this.random.nextDouble() * Math.PI * 2;
            Vec3d p = this.getEntityPos().add(Math.cos(a) * 4.0, 0.5, Math.sin(a) * 4.0);
            d.refreshPositionAndAngles(p.x, p.y, p.z, this.random.nextFloat() * 360F, 0F);
            d.initialize(world, world.getLocalDifficulty(BlockPos.ofFloored(p)), SpawnReason.MOB_SUMMONED, null);
            d.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
            d.equipStack(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            d.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0.0F);
            d.setEquipmentDropChance(EquipmentSlot.HEAD, 0.0F);
            LivingEntity t = this.getTarget();
            if (t != null) d.setTarget(t);
            world.spawnEntity(d);
            world.spawnParticles(ParticleTypes.BUBBLE_POP, p.x, p.y + 1, p.z, 20, 0.4, 0.8, 0.4, 0.05);
        }
    }

    protected void onPhase(ServerWorld world, int phase) {
        this.callDrowned(world, 2 + phase);
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_DROWNED_AMBIENT_WATER;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_DROWNED_HURT_WATER;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_WITHER_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 2.5F;
    }

    @Override
    public float getSoundPitch() {
        return 0.55F;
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
