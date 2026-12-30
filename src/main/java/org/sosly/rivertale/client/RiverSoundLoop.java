package org.sosly.rivertale.client;

import javax.annotation.Nullable;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.client.RiverAudioMix.Target;

final class RiverSoundLoop extends AbstractTickableSoundInstance {
    private static final float GAIN_STEP = 0.25f;
    private static final float SILENCE = 0.001f;
    private float targetGain;

    RiverSoundLoop(Target target) {
        super(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(RiverTale.MOD_ID, target.layer().sound)),
            SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
        looping = true;
        attenuation = Attenuation.NONE;
        volume = 0;
        pitch = target.layer().pitch;
        aimAt(target);
    }

    void aimAt(@Nullable Target target) {
        if (target == null) {
            targetGain = 0;
            return;
        }
        x = target.pos().getX() + 0.5;
        y = target.pos().getY() + RiverAudioMix.WATER_SURFACE_OFFSET;
        z = target.pos().getZ() + 0.5;
        targetGain = target.gain();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        volume = Mth.lerp(GAIN_STEP, volume, targetGain);
        if (targetGain == 0 && volume < SILENCE) {
            stop();
        }
    }
}
