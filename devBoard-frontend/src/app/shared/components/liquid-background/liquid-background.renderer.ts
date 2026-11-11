import { LIQUID_FRAGMENT_SHADER, LIQUID_VERTEX_SHADER } from './liquid-background.shaders';

export const LIQUID_COLORS = ['background', 'ambient', 'deep', 'light', 'highlight', 'fog', 'core'] as const;
export type LiquidPalette = Record<typeof LIQUID_COLORS[number], number[]>;

/** Owns GPU resources only; Angular and browser lifecycle live in the component. */
export class LiquidBackgroundRenderer {
  private program: WebGLProgram | null = null;
  private buffer: WebGLBuffer | null = null;
  private shaders: WebGLShader[] = [];
  private uniforms = new Map<string, WebGLUniformLocation>();

  constructor(private readonly gl: WebGLRenderingContext) {
    try {
      const vertex = this.compile(gl.VERTEX_SHADER, LIQUID_VERTEX_SHADER);
      const fragment = this.compile(gl.FRAGMENT_SHADER, LIQUID_FRAGMENT_SHADER);
      this.program = gl.createProgram();
      if (!this.program) throw new Error('WebGL program unavailable');
      gl.attachShader(this.program, vertex);
      gl.attachShader(this.program, fragment);
      gl.linkProgram(this.program);
      if (!gl.getProgramParameter(this.program, gl.LINK_STATUS)) throw new Error('WebGL link failed');
      gl.useProgram(this.program);

      this.buffer = gl.createBuffer();
      if (!this.buffer) throw new Error('WebGL buffer unavailable');
      gl.bindBuffer(gl.ARRAY_BUFFER, this.buffer);
      gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW);
      const position = gl.getAttribLocation(this.program, 'a_position');
      gl.enableVertexAttribArray(position);
      gl.vertexAttribPointer(position, 2, gl.FLOAT, false, 0, 0);
      for (const name of ['resolution', 'time', 'emphasis', ...LIQUID_COLORS]) {
        const location = gl.getUniformLocation(this.program, `u_${name}`);
        if (location === null) throw new Error(`Missing WebGL uniform: ${name}`);
        this.uniforms.set(name, location);
      }
    } catch (error) {
      this.destroy();
      throw error;
    }
  }

  resize(width: number, height: number): boolean {
    // Effective DPR is at most 1, including on high density mobile displays.
    const scale = Math.min(1, Math.sqrt(1_500_000 / Math.max(1, width * height)));
    const canvas = this.gl.canvas;
    const targetWidth = Math.max(1, Math.floor(width * scale));
    const targetHeight = Math.max(1, Math.floor(height * scale));
    const changed = canvas.width !== targetWidth || canvas.height !== targetHeight;
    // Assigning even an unchanged canvas size clears its drawing buffer.
    if (changed) {
      canvas.width = targetWidth;
      canvas.height = targetHeight;
    }
    this.gl.viewport(0, 0, canvas.width, canvas.height);
    this.gl.uniform2f(this.uniforms.get('resolution')!, canvas.width, canvas.height);
    return changed;
  }

  setPalette(palette: LiquidPalette, emphasis: number): void {
    for (const name of LIQUID_COLORS) {
      this.gl.uniform3fv(this.uniforms.get(name)!, palette[name]);
    }
    this.gl.uniform1f(this.uniforms.get('emphasis')!, emphasis);
  }

  draw(time: number): void {
    this.gl.uniform1f(this.uniforms.get('time')!, time);
    this.gl.drawArrays(this.gl.TRIANGLES, 0, 3);
  }

  destroy(): void {
    if (this.buffer) this.gl.deleteBuffer(this.buffer);
    if (this.program) this.gl.deleteProgram(this.program);
    this.shaders.forEach(shader => this.gl.deleteShader(shader));
    this.buffer = null;
    this.program = null;
    this.shaders = [];
    this.uniforms.clear();
  }

  private compile(type: number, source: string): WebGLShader {
    const shader = this.gl.createShader(type);
    if (!shader) throw new Error('WebGL shader unavailable');
    this.shaders.push(shader);
    this.gl.shaderSource(shader, source);
    this.gl.compileShader(shader);
    if (!this.gl.getShaderParameter(shader, this.gl.COMPILE_STATUS)) throw new Error('WebGL compile failed');
    return shader;
  }
}
