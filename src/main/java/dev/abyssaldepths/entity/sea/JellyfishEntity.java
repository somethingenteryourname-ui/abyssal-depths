package dev.abyssaldepths.entity.sea;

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
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/** Glowing jellyfish: drifts and pulses, and stings anything that bumps into it. */
public class JellyfishEntity extends AbyssCreature {
    private static final Profile PROFILE = Profile.of().band(-260, 40).speed(0.03, 0.05).kind(Profile.Kind.DRIFTER).drag(0.93);

    public JellyfishEntity(EntityType<? extends JellyfishEntity> type, World world) {
        super(type, world);
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    @Override
    protected int variantCount() {
        return 3;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 6.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.2);
    }

    @Override
    protected void mobTick(ServerWorld world) {
        super.mobTick(world);
        if (this.age % 10 == 0 && this.isTouchingWater()) {
            for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, this.getBoundingBox().expand(0.15),
                    e -> e != this && !(e instanceof JellyfishEntity) && e.isAlive())) {
                if (e instanceof PlayerEntity p && (p.isCreative() || p.isSpectator())) continue;
                if (e.damage(world, world.getDamageSources().mobAttack(this), 2.0F)) {
                    e.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON, 80, 0), this);
                    this.playSound(SoundEvents.ENTITY_PUFFER_FISH_STING, 1.0F, 1.3F);
                }
            }
        }
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_SQUID_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_SQUID_DEATH;
    }

    @Override
    protected SoundEvent getFlopSound() {
        return SoundEvents.ENTITY_SQUID_HURT;
    }
}
