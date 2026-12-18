package dev.abyssaldepths.entity.sea;

import dev.abyssaldepths.entity.AbyssCreature;
import dev.abyssaldepths.entity.Profile;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

public class VampireSquidEntity extends AbyssCreature {
    private static final Profile PROFILE = Profile.of().band(-330, -70).speed(0.06, 0.28).agility(0.1F, 10.0F).shy().wander(10, 5).special(36);

    public VampireSquidEntity(EntityType<? extends VampireSquidEntity> type, World world) {
        super(type, world);
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 12.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.5);
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.ENTITY_GLOW_SQUID_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_GLOW_SQUID_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_GLOW_SQUID_DEATH;
    }

    private int inkCooldown;

    @Override
    protected void onHurtBy(ServerWorld world, LivingEntity attacker) {
        super.onHurtBy(world, attacker);
        this.cloak(world);
    }

    @Override
    protected void brainTick(ServerWorld world) {
        if (this.inkCooldown > 0) this.inkCooldown--;
        if (this.threat != null && this.threatTimer == 39) this.cloak(world);
        super.brainTick(world);
    }

    /** Pulls its webbed arms over itself and squirts a cloud of glowing mucus. */
    private void cloak(ServerWorld world) {
        if (this.inkCooldown > 0) return;
        this.inkCooldown = 100;
        this.playSpecial(world);
        world.spawnParticles(ParticleTypes.GLOW_SQUID_INK, this.getX(), this.getY() + 0.5, this.getZ(), 40, 0.6, 0.6, 0.6, 0.08);
        this.playSound(SoundEvents.ENTITY_GLOW_SQUID_SQUIRT, 1.0F, 1.2F);
    }
}
