#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
uniform samplerExternalOES video;
uniform float peak;
uniform vec2 texel;
in vec2 uv;
out vec4 color;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
const float WHITE = 203.0 / 10000.0; // Ordinary white in PQ's 10,000 nit range (ITU-R BT.2408).

vec3 linear(vec2 at) { return pow(clamp(texture(video, at).rgb, 0.0, 1.0), vec3(2.2)); }

vec3 pq(vec3 l) {
  vec3 p = pow(clamp(l, 0.0, 1.0), vec3(0.1593017578125));
  return pow((0.8359375 + 18.8515625 * p) / (1.0 + 18.6875 * p), vec3(78.84375));
}

void main() {
  vec3 c = linear(uv);
  // Gain follows the light around a pixel as much as the pixel, so edges and noise are not exaggerated.
  float around = dot(linear(uv + texel * vec2(3, 0)) + linear(uv - texel * vec2(3, 0)) + linear(uv + texel * vec2(0, 3)) + linear(uv - texel * vec2(0, 3)), LUMA) / 4.0;
  float t = clamp((mix(dot(c, LUMA), around, 0.5) - 0.55) / 0.45, 0.0, 1.0);
  c *= pow(peak, t * t * (3.0 - 2.0 * t));
  // BT.709 to BT.2020 primaries; written by column.
  c = mat3(0.6274, 0.0691, 0.0164, 0.3293, 0.9195, 0.0880, 0.0433, 0.0114, 0.8956) * c;
  float grain = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
  color = vec4(pq(c * WHITE) + grain / 1023.0, 1.0);
}
