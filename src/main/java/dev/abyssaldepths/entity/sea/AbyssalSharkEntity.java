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

public class AbyssalSharkEntity extends AbyssCreature {
    private static final Profile PROFILE = Profile.of().band(-420, 0).speed(0.14, 0.38).agility(0.09F, 9.0F).hunts(Profile.Hunt.PLAYERS_AND_FISH, 20.0).bite(1.0, 24).wander(20, 6).lookahead(2.0);

    public AbyssalSharkEntity(EntityType<? extends AbyssalSharkEntity> type, World world) {
        super(type, world);
    }

    @Override
    public Profile profile() {
        return PROFILE;
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.MAX_HEALTH, 30.0)
                .add(EntityAttributes.MOVEMENT_SPEED, 0.5)
                .add(EntityAttributes.ATTACK_DAMAGE, 6.0)
                .add(EntityAttributes.FOLLOW_RANGE, 24.0);
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_DOLPHIN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_DOLPHIN_DEATH;
    }
}
