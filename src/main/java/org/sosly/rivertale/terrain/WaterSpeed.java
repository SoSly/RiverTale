package org.sosly.rivertale.terrain;

/** Water speed in blocks per tick at one block of a proposed fill. */
@FunctionalInterface
public interface WaterSpeed {
    double at(int y, int bottom, int top);
}
