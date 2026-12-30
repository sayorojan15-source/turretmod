package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The GDA Drop Trooper and his blaster as Minecraft style blocks, one list of faces per jointed part. The blocks
 * themselves are laid out in tools/gen_trooper.py. +z is forward, its right is -x. No Minecraft types.
 */
public final class TrooperMesh {
    public static final float THIGH = 7F, SHIN = 7F, NECK = 12.6F, SHOULDER_X = 7.8F, SHOULDER_Y = 9.4F;
    public static final float UPPER = 5.8F, LOWER = 7.2F, ANKLE = 2.4F;
    /** Where the bolts leave the gun, in its own pixels. */
    public static final float MUZZLE_Y = -6.75F, MUZZLE_Z = 15F;

    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new ConcurrentHashMap<>();

    private TrooperMesh() {}

    public static List<Quad> part(String name) {
        return PARTS.computeIfAbsent(name, key -> {
            List<Quad> quads = new ArrayList<>();
            for (float[] box : TrooperBoxes.part(key)) {
                BlockyMesh.build(box, TrooperBoxes.TEX_W, TrooperBoxes.TEX_H,
                        (p, uv, nx, ny, nz, glow) -> quads.add(new Quad(p, uv, nx, ny, nz, glow)));
            }
            return quads;
        });
    }
}
