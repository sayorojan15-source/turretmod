#version 150

uniform sampler2D DiffuseSampler;

uniform vec2 OutSize;
uniform float Strength;
uniform float Progress;
uniform float Shock;
uniform float Clock;
uniform float CenterX;
uniform float CenterY;

in vec2 texCoord;

out vec4 fragColor;

float hash(float n) {
    return fract(sin(n * 127.1) * 43758.5453);
}

void main() {
    vec2 centre = vec2(CenterX, CenterY);
    float aspect = OutSize.x / OutSize.y;
    vec2 d = (texCoord - centre) * vec2(aspect, 1.0);
    float r = length(d);
    vec2 way = d / max(r, 0.0001);
    float grip = exp(-r * 2.2);

    // twisted round the spot, one way and then the other
    float turn = Strength * grip * (1.6 * sin(Clock * 0.9) + 0.5 * sin(Clock * 2.3));
    way = mat2(cos(turn), sin(turn), -sin(turn), cos(turn)) * way;

    // pinched in towards it, breathing, with ripples running outwards
    float far = r * (1.0 + Strength * grip * (0.7 + 0.3 * sin(Clock * 3.0)));
    far += Strength * (0.3 + Progress) * 0.022 * sin(r * 34.0 - Clock * 10.0) * exp(-r);

    float ring = 0.0;
    if (Shock >= 0.0) {
        float off = r - Shock * 1.7;
        ring = exp(-off * off * 220.0) * (1.0 - Shock);
        far -= ring * 0.14;
    }

    vec2 uv = centre + way * far / vec2(aspect, 1.0);
    // the whole view swimming
    uv += Strength * Progress * 0.009 * vec2(sin(uv.y * 23.0 + Clock * 5.0), sin(uv.x * 19.0 - Clock * 4.0));

    // strips of the picture slipping sideways near the end
    float late = clamp((Progress - 0.7) / 0.3, 0.0, 1.0);
    float roll = hash(floor(texCoord.y * 36.0) + floor(Clock * 11.0) * 41.0);
    if (roll > 0.86) {
        uv.x += (roll - 0.93) * 0.55 * Strength * late;
    }

    vec2 split = way / vec2(aspect, 1.0) * (Strength * (0.006 + 0.03 * grip) + ring * 0.03);
    vec3 colour = vec3(texture(DiffuseSampler, clamp(uv + split, 0.0, 1.0)).r,
                       texture(DiffuseSampler, clamp(uv, 0.0, 1.0)).g,
                       texture(DiffuseSampler, clamp(uv - split, 0.0, 1.0)).b);

    float grey = dot(colour, vec3(0.3, 0.59, 0.11));
    colour = mix(colour, vec3(grey) * vec3(0.75, 0.9, 1.25), Strength * Progress * 0.6);
    colour *= 1.0 - Strength * Progress * 0.55 * smoothstep(0.35, 1.1, r);
    colour += vec3(0.5, 0.75, 1.0) * ring * 0.5;
    if (Shock >= 0.0) {
        colour += vec3(0.85, 0.92, 1.0) * max(0.0, 1.0 - Shock * 5.0) * Strength;
    }
    fragColor = vec4(colour, 1.0);
}
