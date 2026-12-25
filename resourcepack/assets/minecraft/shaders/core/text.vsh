#version 330
#extension GL_ARB_separate_shader_objects : require

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 3) in ivec2 UV2;
#endif

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif

layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
#else
    vertexColor = Color;
#endif
    texCoord0 = UV0;

#ifdef IS_GUI
    ivec3 tag = ivec3(round(Color.rgb * 255.0));
    int rows = 231 - tag.g;
    bool craft = tag.b >= 32 && tag.b < 41;
    bool ally = tag.b >= 48 && tag.b < 50;
    bool hub = (tag.b >= 2 && tag.b <= 5) || craft || ally;
    bool gate = tag.b == 1 || (tag.b >= 16 && tag.b < 19);
    if (tag.r == 25 && rows >= 0 && rows <= 48 && (hub || gate)) {
        // GUI 射影から論理寸法を復元。本文が下端に近い時は上へ詰める。
        vec2 screen = ceil(2.0 / abs(vec2(ProjMat[0][0], ProjMat[1][1])) - 0.001);
        float padding = float(rows * 9);
        float bottom = (hub ? 232.0 : 187.0) + padding;
        vec2 origin = vec2(floor(screen.x * 0.5) - 150.0,
                           clamp(screen.y - bottom, 33.0, 63.0) + 4.0 + padding);
        int tile = tag.b % 16;
        // 工房の詳細は左上、右上、左下、右下の順。
        int part = tag.b - 2;
        vec2 offset = hub ? vec2(23 + 60 * (part % 2), 36 + 72 * (part / 2)) : vec2(9, 27);
        vec2 size = hub ? vec2(60, 72) : vec2(120, 90);
        if (craft || ally) {
            offset = craft ? vec2(160 + 40 * (tile % 3), 45 + 36 * (tile / 3))
                           : vec2(178 + 44 * tile, 45);
            size = vec2(36);
        } else if (tag.b >= 16) {
            offset = vec2(138 + 52 * tile, 27);
            size = vec2(49, 27);
        }
        // 頂点番号は描画バッチに依存する。パネル・枠は必ずアトラスの中央をまたぐ。
        vec2 uv = step(vec2(0.5), UV0);
        gl_Position.xy = (ProjMat * vec4(origin + offset + uv * size, 0.0, 1.0)).xy;
        vertexColor.rgb = vec3(1.0);
    }
#endif
}
