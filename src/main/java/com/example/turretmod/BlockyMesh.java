package com.example.turretmod;

/** Turns a row of a generated block table into its six textured faces. No Minecraft types. */
final class BlockyMesh {
    interface Sink {
        void quad(float[] p, float[] uv, float nx, float ny, float nz, boolean glow);
    }

    // For each face: which end of x, y, z the four corners take, going top left, bottom left, bottom right, top right.
    private static final int[][] CORNERS = {
            {0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1}, // front
            {1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0}, // back
            {0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1}, // its right, -x
            {1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0}, // its left, +x
            {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0}, // top
            {0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1}, // bottom
    };
    private static final float[][] NORMALS = {{0, 0, 1}, {0, 0, -1}, {-1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, -1, 0}};

    private BlockyMesh() {}

    /** Turns (x, y, z) about one axis through the pivot the box names. */
    private static void turn(float[] v, float[] box, boolean direction) {
        int axis = (int) box[7];
        if (axis < 0) return;
        double a = Math.toRadians(box[8]);
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        int i = axis == 0 ? 1 : axis == 1 ? 2 : 0, j = axis == 0 ? 2 : axis == 1 ? 0 : 1;
        float pi = direction ? 0 : box[9 + i], pj = direction ? 0 : box[9 + j];
        float u = v[i] - pi, w = v[j] - pj;
        v[i] = pi + u * c - w * s;
        v[j] = pj + u * s + w * c;
    }

    static void build(float[] box, int texW, int texH, Sink sink) {
        for (int face = 0; face < 6; face++) {
            float[] p = new float[12];
            for (int k = 0; k < 4; k++) {
                float[] v = new float[3];
                for (int i = 0; i < 3; i++) v[i] = box[CORNERS[face][k * 3 + i] * 3 + i];
                turn(v, box, false);
                System.arraycopy(v, 0, p, k * 3, 3);
            }
            float[] n = NORMALS[face].clone();
            turn(n, box, true);
            int at = 12 + face * 4;
            float u0 = (box[at] + 0.02F) / texW, v0 = (box[at + 1] + 0.02F) / texH;
            float u1 = (box[at] + box[at + 2] - 0.02F) / texW, v1 = (box[at + 1] + box[at + 3] - 0.02F) / texH;
            sink.quad(p, new float[]{u0, v0, u0, v1, u1, v1, u1, v0}, n[0], n[1], n[2], box[6] > 0);
        }
    }
}
