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
    int tile = tag.b - 16;
    if (tag.r == 25 && tag.g == 231 && (tag.b == 1 || (tile >= 0 && tile < 9))) {
        // 26.3 の GUI 射影から論理寸法を復元。中央基準でヘッダーと本文の余白を補正する。
        vec2 screen = round(2.0 / abs(vec2(ProjMat[0][0], ProjMat[1][1])));
        vec2 center = floor(screen * 0.5);
        vec2 origin = center + vec2(-150.0, min(63.0, screen.y - 187.0) + 4.0 - center.y);
        vec2 offset = tag.b == 1 ? vec2(9, 27) : vec2(138 + 52 * (tile % 3), 27 + 27 * (tile / 3));
        vec2 size = tag.b == 1 ? vec2(120, 90) : vec2(49, 27);
        // 頂点番号は描画バッチに依存する。パネル・枠は必ずアトラスの中央をまたぐ。
        vec2 uv = step(vec2(0.5), UV0);
        gl_Position.xy = (ProjMat * vec4(origin + offset + uv * size, 0.0, 1.0)).xy;
        vertexColor.rgb = vec3(1.0);
    }
#endif
}
