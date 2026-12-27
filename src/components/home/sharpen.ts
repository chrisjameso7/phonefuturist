import * as THREE from 'three';

// Filter a bounded patch of the resolved, tone-mapped framebuffer. The
// transparent silhouette, shadows and all editorial DOM remain untouched.
export function sharpening(renderer: THREE.WebGLRenderer) {
  const scene = new THREE.Scene();
  const camera = new THREE.Camera();
  const origin = new THREE.Vector2();
  let source: THREE.FramebufferTexture | undefined;
  const material = new THREE.ShaderMaterial({
    depthTest: false, depthWrite: false, blending: THREE.NoBlending, toneMapped: false,
    uniforms: { image: { value: null as THREE.FramebufferTexture | null } },
    vertexShader: `varying vec2 vUv;
      void main() { vUv = uv; gl_Position = vec4(position.xy, 0., 1.); }`,
    fragmentShader: `uniform sampler2D image;
      varying vec2 vUv;
      void main() {
        vec2 d = 1. / vec2(textureSize(image, 0));
        vec4 c = texture2D(image, vUv);
        if (c.a < .999) discard;
        vec4 around = texture2D(image, vUv + vec2(d.x, 0.)) + texture2D(image, vUv - vec2(d.x, 0.))
                    + texture2D(image, vUv + vec2(0., d.y)) + texture2D(image, vUv - vec2(0., d.y));
        float fade = 1. - smoothstep(.38, .50, max(abs(vUv.x - .5), abs(vUv.y - .5)));
        vec3 detail = clamp(c.rgb - around.rgb * .25, -.08, .08);
        gl_FragColor = vec4(c.rgb + .19 * detail * fade * step(3.99, around.a), c.a);
      }`,
  });
  const quad = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), material);
  quad.frustumCulled = false;
  scene.add(quad);
  return {
    draw(x: number, y: number) {
      const { width, height } = renderer.domElement;
      const size = Math.min(width, height, 1536);
      if (source?.image.width !== size) {
        source?.dispose();
        source = new THREE.FramebufferTexture(size, size);
        material.uniforms.image.value = source;
      }
      origin.set(Math.round(THREE.MathUtils.clamp(x * width - size / 2, 0, width - size)),
        Math.round(THREE.MathUtils.clamp((1 - y) * height - size / 2, 0, height - size)));
      renderer.copyFramebufferToTexture(source, origin);
      renderer.setViewport(origin.x, origin.y, size, size);
      renderer.autoClear = false;
      renderer.render(scene, camera);
      renderer.autoClear = true;
      renderer.setViewport(0, 0, width, height);
    },
    dispose() {
      source?.dispose();
      quad.geometry.dispose();
      material.dispose();
    },
  };
}
