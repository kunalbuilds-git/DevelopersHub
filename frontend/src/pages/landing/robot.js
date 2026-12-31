import * as THREE from 'three'
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js'

export function mountRobot(host, onLost) {
  const renderer = new THREE.WebGLRenderer({ alpha: true, antialias: true })
  renderer.setSize(280, 250)
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2))
  const canvas = renderer.domElement
  const scene = new THREE.Scene()
  const camera = new THREE.PerspectiveCamera(35, 280 / 250, 0.1, 50)
  camera.position.z = 5.6
  const room = new RoomEnvironment()
  const generator = new THREE.PMREMGenerator(renderer)
  const env = generator.fromScene(room, 0.04)
  scene.environment = env.texture
  room.dispose()
  generator.dispose()

  const head = new THREE.Group()
  scene.add(head)
  const chrome = new THREE.MeshStandardMaterial({ color: 0xe2e7ff, metalness: 1, roughness: 0.12 })
  const glass = new THREE.MeshPhysicalMaterial({
    color: 0x050510,
    metalness: 0.5,
    roughness: 0.14,
    clearcoat: 0.4,
  })
  const glow = new THREE.MeshBasicMaterial({ color: 0xb9d9ff })
  function part(geometry, material, x, y, z) {
    const mesh = new THREE.Mesh(geometry, material)
    mesh.position.set(x, y, z)
    head.add(mesh)
    return mesh
  }
  part(new THREE.SphereGeometry(1, 64, 48), chrome, 0, 0, 0).scale.set(1.24, 1, 0.98)
  part(new THREE.SphereGeometry(1, 64, 48), glass, 0, 0, 0.47).scale.set(1.12, 0.68, 0.6)
  const eyes = [-1, 1].map((side) => {
    part(new THREE.CylinderGeometry(0.32, 0.32, 0.22, 48), chrome, side * 1.23, 0, 0).rotation.z =
      Math.PI / 2
    part(new THREE.CylinderGeometry(0.22, 0.22, 0.04, 48), glass, side * 1.35, 0, 0).rotation.z =
      Math.PI / 2
    return part(new THREE.CapsuleGeometry(0.075, 0.19, 8, 16), glow, side * 0.32, 0.02, 1.044)
  })
  part(new THREE.CylinderGeometry(0.025, 0.025, 0.4), chrome, 0, 1.12, 0)
  part(new THREE.SphereGeometry(0.1, 24, 16), glow, 0, 1.35, 0)
  part(new THREE.TorusGeometry(0.73, 0.046, 16, 80), chrome, 0, -1.22, 0).rotation.x = 1.42
  const blue = new THREE.PointLight(0x345fff, 22)
  blue.position.set(-2, -2, 2)
  scene.add(blue)
  const motion = matchMedia('(prefers-reduced-motion: reduce)')
  let x = 0,
    y = 0,
    frame
  function follow(e) {
    const r = canvas.getBoundingClientRect()
    x = THREE.MathUtils.clamp((e.clientX - r.left - r.width / 2) / 460, -0.68, 0.68)
    y = THREE.MathUtils.clamp((e.clientY - r.top - r.height / 2) / 460, -0.4, 0.4)
  }
  function render(now) {
    const still = motion.matches,
      t = now / 1000
    head.rotation.y = still ? 0 : THREE.MathUtils.lerp(head.rotation.y, x, 0.09)
    head.rotation.x = still ? 0 : THREE.MathUtils.lerp(head.rotation.x, y, 0.09)
    head.position.y = still ? 0 : Math.sin(t * 1.7) * 0.075
    for (const eye of eyes)
      eye.scale.y = still ? 1 : Math.max(0.06, Math.min(1, Math.abs((t % 4) - 2) * 11))
    renderer.render(scene, camera)
    if (!still) frame = requestAnimationFrame(render)
  }
  function sync() {
    cancelAnimationFrame(frame)
    if (!document.hidden) render(performance.now())
  }
  function lost() {
    cancelAnimationFrame(frame)
    canvas.hidden = true
    onLost()
  }
  host.appendChild(canvas)
  canvas.addEventListener('webglcontextlost', lost)
  window.addEventListener('pointermove', follow)
  motion.addEventListener('change', sync)
  document.addEventListener('visibilitychange', sync)
  sync()
  return () => {
    cancelAnimationFrame(frame)
    window.removeEventListener('pointermove', follow)
    motion.removeEventListener('change', sync)
    document.removeEventListener('visibilitychange', sync)
    canvas.removeEventListener('webglcontextlost', lost)
    head.children.forEach((m) => m.geometry.dispose())
    for (const resource of [chrome, glass, glow, env, renderer]) resource.dispose()
    canvas.remove()
  }
}
