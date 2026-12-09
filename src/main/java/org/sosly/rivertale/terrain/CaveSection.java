package org.sosly.rivertale.terrain;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;

/** Above-water shape of a covered river column, including the exposed cliff near a mouth. */
public record CaveSection(double progress, BankProfile bank, int headroom, int shelfRise) {
    public static final int MAX_SHOULDER = 6;
    private static final int REACH = 20;
    private static final ImprovedNoise ROCK = new ImprovedNoise(RandomSource.create(0xCEDA72L));

    public static double progress(double fromEntry, double toExit) {
        double reach = Math.min(REACH, (fromEntry + toExit) / 3);
        return reach > 0 ? Math.min(1, Math.min(fromEntry, toExit) / reach) : 1;
    }

    public static CaveSection at(int x, int z, double offset, double wetRadius, int tunnelHeight,
                                 double progress, BankProfile bank) {
        double waterY = bank.referenceY();
        double grain = ROCK.noise(x / 5.0, waterY / 5.0, z / 5.0);
        double seams = ROCK.noise(x / 11.0, waterY / 3.0, z / 11.0);
        double shoulder = Mth.clamp(2.5 + 4 * seams + 1.5 * grain, 0.5, MAX_SHOULDER);
        double side = offset / (wetRadius + shoulder);
        double dome = Math.sqrt(Math.max(0, 1 - side * side));
        double mouth = (tunnelHeight + 3 + 2 * grain) * dome;
        double interior = Math.min(tunnelHeight, (tunnelHeight + 2 * grain) * dome);
        int height = (int) Math.round(Mth.lerp(progress * progress * (3 - 2 * progress), mouth, interior));
        int shelfRise = Mth.floor(bank.distance() * Mth.clamp(0.45 + 0.65 * grain, 0.15, 0.9));
        return new CaveSection(progress, bank, height, shelfRise);
    }

    public void cutSide(int x, int z, int ground, List<CarveProposal> cuts) {
        if (bank.distance() <= 0) {
            return;
        }
        int waterY = (int) bank.referenceY();
        int bottom = waterY + 1 + shelfRise;
        int top = Math.min(waterY + headroom, ground - 1);
        if (bottom <= top) {
            cuts.add(CarveProposal.face(x, z, bottom, top));
        }
    }

    public void cutFace(int x, int z, int ground, List<CarveProposal> cuts) {
        if (progress >= 1 || ground <= bank.referenceY() || bank.distance() >= bank.reach()) {
            return;
        }
        double shoulder = 1 - bank.distance() / bank.reach();
        double relief = Mth.clamp(ROCK.noise(x / 16.0, bank.referenceY() / 24, z / 16.0), -1, 1);
        double foot = wallFoot(ground, shoulder, relief);
        double run = Mth.clamp((ground - foot) / 6, 1, 12);
        double inward = progress * REACH / shoulder;
        double rise = Mth.clamp((inward - (3 + relief)) / run, 0, 1);
        int surface = (int) Math.round(Mth.lerp(rise, foot, ground));
        if (surface < ground) {
            cuts.add(CarveProposal.face(x, z, surface + 1, ground));
        }
    }

    private double wallFoot(int ground, double shoulder, double relief) {
        double weathering = (2 + 1.5 * relief) * shoulder;
        double inset = Math.max(0, bank.distance() - weathering);
        double insetFloor = new BankProfile(bank.referenceY(), inset, bank.reach()).targetY(ground);
        return Math.max(insetFloor, bank.targetY(ground) - weathering);
    }
}
