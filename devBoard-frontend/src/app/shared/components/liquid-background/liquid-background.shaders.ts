export const LIQUID_VERTEX_SHADER = `
attribute vec2 a_position;
void main() {
  gl_Position = vec4(a_position, 0.0, 1.0);
}
`;

export const LIQUID_FRAGMENT_SHADER = `
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform vec2 u_resolution;
uniform float u_time;
uniform float u_emphasis;
uniform vec3 u_background;
uniform vec3 u_ambient;
uniform vec3 u_deep;
uniform vec3 u_light;
uniform vec3 u_highlight;
uniform vec3 u_fog;
uniform vec3 u_core;

void main() {
  vec2 uv = gl_FragCoord.xy / u_resolution;
  float t = u_time;
  float aspect = u_resolution.x / u_resolution.y;
  float mobile = 1.0 - smoothstep(0.65, 1.1, aspect);
  vec2 center = vec2(0.70 + 0.065 * sin(t * 0.24),
                     0.53 + 0.08 * cos(t * 0.19));
  center.x += mobile * 0.16;
  vec2 p = (uv - center) * vec2(aspect, 1.0);
  p /= mix(1.0, 0.83, mobile);
  p.x += 0.055 * sin(p.y * 5.0 + t * 0.62);
  p.y += 0.045 * sin(p.x * 4.0 - t * 0.53);

  float angle = atan(p.y, p.x);
  float radius = length(p * vec2(0.90, 1.0));
  float fold = 0.075 * sin(angle * 3.0 + t * 0.51)
             + 0.035 * sin(angle * 5.0 - t * 0.67)
             + 0.020 * sin(angle * 8.0 + t * 0.32);
  float shell = 0.37 + 0.025 * sin(t * 0.39) + fold;
  float d = abs(radius - shell);
  float band = exp(-d * 17.0);
  float edge = exp(-d * 100.0);
  float filaments = pow(0.5 + 0.5 * sin(
    radius * 85.0 + angle * 4.0 + t * 1.35
    + 2.5 * sin(angle * 3.0 - t * 0.47)), 5.0);
  float directional = 0.48 + 0.52 * pow(0.5 + 0.5 * sin(angle * 2.0 - t * 0.21), 2.0);
  float hollow = smoothstep(shell * 0.40, shell * 0.95, radius);
  float wave = p.y + 0.14 * sin(p.x * 3.2 + t * 0.43)
                   + 0.075 * sin(p.x * 6.1 - t * 0.58);
  float ribbon = exp(-abs(wave + 0.19) * 32.0)
               * (0.35 + 0.65 * pow(sin(p.x * 2.0 + t * 0.13), 2.0));
  float fog = exp(-radius * radius * 2.0) * 0.14;
  float membrane = band * hollow * directional;
  float intensity = clamp(membrane * 0.12 + edge * directional * 0.13
                    + filaments * membrane * 0.075 + ribbon * 0.035 + fog * 0.15, 0.0, 0.28);

  vec3 color = mix(u_background, u_fog, fog * 0.22);
  color = mix(color, u_core, (1.0 - hollow) * exp(-radius * radius * 8.0));
  vec3 light = mix(u_deep, u_ambient, hollow);
  light = mix(light, u_light, filaments * 0.48);
  light = mix(light, u_highlight, edge * directional * 0.55);
  color = mix(color, light, min(intensity * u_emphasis, 1.0));
  gl_FragColor = vec4(color, 1.0);
}
`;
