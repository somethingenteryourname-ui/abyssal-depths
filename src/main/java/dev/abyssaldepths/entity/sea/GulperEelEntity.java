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

public class GulperEelEntity extends AbyssCreature {
    private static final Profile PROFILE = Profile.of().band(-450, -90).speed(0.09, 0.3).agility(0.1F, 10.0F).hunts(Profile.Hunt.PLAYERS_AND_FISH, 11.0).bite(1.0, 26).wander(14, 5);

    public GulperEelEntity(EntityType<? extends GulperEelEntity> type, World world) {
        super(type, world);
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 18.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.5)
                .add(EntityAttributes.ATTACK_DAMAGE, 3.0)
                .add(EntityAttributes.FOLLOW_RANGE, 24.0);
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_SALMON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_SALMON_DEATH;
    }
}
