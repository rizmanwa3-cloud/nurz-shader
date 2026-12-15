#version 150

uniform sampler2D uDepth;
uniform sampler3D uLight;    // rgb = cahaya yang terlihat, a = cahaya tanpa bayangan
uniform sampler3D uVanilla;  // r = cahaya blok vanilla, g = cahaya langit
uniform mat4 uInverseViewProjection;
uniform vec3 uOrigin;        // sudut area, relatif terhadap kamera
uniform vec3 uSize;
uniform float uDay;
uniform float uShadowStrength;
uniform float uColorStrength;

out vec4 fragColor;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(uDepth, pixel, 0).r;
    vec2 uv = gl_FragCoord.xy / vec2(textureSize(uDepth, 0));
    vec4 h = uInverseViewProjection * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    vec3 position = h.xyz / h.w;

    // normal permukaan dari turunan posisi (dihitung sebelum discard apa pun)
    vec3 normal = normalize(cross(dFdx(position), dFdy(position)));
    if (dot(normal, position) > 0.0) normal = -normal;
    if (depth >= 1.0) discard;

    vec3 coord = (position + normal * 0.3 - uOrigin) / uSize;
    vec3 edge = min(coord, 1.0 - coord) * uSize;
    float fade = clamp(min(min(edge.x, edge.y), edge.z) / 6.0, 0.0, 1.0);
    if (fade <= 0.0) discard;

    vec4 light = texture(uLight, coord);
    if (light.a < 0.006) discard;
    vec2 vanilla = texture(uVanilla, (position + normal * 0.5 - uOrigin) / uSize).rg;

    // seberapa besar terang piksel ini berasal dari cahaya blok (siang di luar ~ 0)
    float block = vanilla.r;
    float sky = vanilla.g * uDay;
    float share = block * block / (block * block + 1.6 * sky * sky + 0.01);

    float peak = max(max(light.r, light.g), light.b);
    float lit = clamp(peak / light.a, 0.0, 1.0);
    vec3 hue = peak > 0.004 ? light.rgb / peak : vec3(1.0);
    vec3 tinted = hue / max(dot(hue, vec3(0.2126, 0.7152, 0.0722)), 0.45);
    vec3 color = mix(vec3(1.0), tinted, uColorStrength * smoothstep(0.02, 0.15, peak));
    vec3 multiplier = color * mix(1.0 - uShadowStrength, 1.0, lit);
    multiplier = mix(vec3(1.0), multiplier, share * fade * smoothstep(0.006, 0.06, light.a));

    fragColor = vec4(clamp(multiplier * 0.5, 0.0, 1.0), 1.0);
}
