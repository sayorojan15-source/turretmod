package com.example.turretmod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Erad MK3 as Minecraft style blocks. Parts: "shell", "door" and "cover" (both centred on their own middle,
 * facing +z), "ring". The blocks themselves are laid out in tools/gen_erad.py. No Minecraft types.
 */
public final class EradMesh {
    public record Quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow) {}

    private static final Map<String, List<Quad>> PARTS = new ConcurrentHashMap<>();

    private EradMesh() {}

    public static List<Quad> part(String name) {
        return PARTS.computeIfAbsent(name, key -> {
            List<Quad> quads = new ArrayList<>();
            for (float[] box : EradBoxes.part(key)) {
                BlockyMesh.build(box, EradBoxes.TEX_W, EradBoxes.TEX_H,
                        (p, uv, nx, ny, nz, glow) -> quads.add(new Quad(p, uv, nx, ny, nz, glow)));
            }
            return quads;
        });
    }
}
