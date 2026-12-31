// Project a belt of upright cards onto the screen. The depth of each point
// controls its distance from the wordmark and apparent size.
export function mountOrbit(root, setSphere) {
  const nodes = [...root.querySelectorAll('.dh-satellite')]
  const motion = window.matchMedia?.('(prefers-reduced-motion: reduce)')
  const compact = window.matchMedia?.('(max-width: 640px)')
  let angle = -0.12,
    velocity = 0,
    tilt = 0,
    time = 0,
    intro = 0
  const start = performance.now()
  let blend = 0
  const phone = [
    [0.94, 0.44], [0.51, 0.94], [-0.51, 0.94], [-0.94, 0.44],
    [-0.94, -0.44], [-0.51, -0.94], [0.51, -0.94], [0.94, -0.44],
  ]
  // Golden-angle spacing distributes points evenly over a sphere.
  const globe = nodes.map((_, i) => {
    const y = (2 * i + 1) / nodes.length - 1
    return { y, radius: Math.sqrt(1 - y * y), longitude: i * Math.PI * (3 - Math.sqrt(5)) }
  })
  let drag,
    moved = false,
    visible = true,
    frame
  function draw() {
    const ease = motion?.matches ? 1 : 1 - (1 - intro) ** 4
    const spread = 0.9 + 0.1 * ease
    const target = Number(root.dataset.sphere === 'true')
    blend = motion?.matches ? target : blend + (target - blend) * 0.13
    const mix = (a, b) => a + (b - a) * blend
    nodes.forEach((node, i) => {
      const a = angle + (i / nodes.length) * 2 * Math.PI
      const depth = Math.sin(a * 2 + i * 2.82 + tilt) * 0.82 + Math.cos(a) * 0.18
      const z = depth * 0.55
      const radius = Math.max(0.86, Math.sqrt(1 - z * z) / (1 - z * 0.27))
      const point = globe[i]
      const longitude = point.longitude + angle
      const gx = point.radius * Math.sin(longitude)
      const gz = point.radius * Math.cos(longitude)
      const yTilt = point.y * Math.cos(tilt) - gz * Math.sin(tilt)
      const zTilt = point.y * Math.sin(tilt) + gz * Math.cos(tilt)
      const perspective = 0.91 / (1 - zTilt * 0.32)
      // Keep two cards on each side of the wordmark on narrow screens.
      // Float around those anchors until dragging opens the full sphere.
      const [orbitX, orbitY] = compact?.matches && phone[i]
        ? [phone[i][0], phone[i][1] + 0.02 * Math.sin(3 * a)]
        : [Math.cos(a) * radius, Math.sin(a) * radius]
      const x = mix(orbitX, gx * perspective * 0.91) * spread
      const y = mix(orbitY, yTilt * perspective * 0.86) * spread
      const scale = mix(1 + depth * (compact?.matches ? 0.035 : 0.12), perspective * 1.08) * ease
      node.style.transform =
        'translate(-50%,-50%) translate(' + x * 50 + 'cqw,' + y * 50 + 'cqh) scale(' + scale + ')'
      node.style.zIndex = Math.round(10 + mix(depth, zTilt) * 8)
      node.style.opacity = String(mix(1, Math.min(1, 1 + zTilt * 0.65)))
    })
  }
  function animate(now) {
    const dt = Math.min((now - time) / 1000, 0.04)
    time = now
    const spinning =
      !drag && root.dataset.paused !== 'true' && !root.matches(':focus-within, :has(button:hover)')
    const entering = intro < 1
    if (entering) intro = Math.min(1, Math.max(0, now - start) / 720)
    if (spinning) {
      angle += (0.07 + blend * 0.08 + velocity) * dt
      velocity *= Math.exp(-4 * dt)
    }
    const target = Number(root.dataset.sphere === 'true')
    if (spinning || drag || entering || Math.abs(target - blend) > 0.0001) draw()
    frame = requestAnimationFrame(animate)
  }
  function sync() {
    cancelAnimationFrame(frame)
    if (visible && !document.hidden && !motion?.matches) frame = requestAnimationFrame(animate)
    else draw()
  }
  function down(e) {
    if (drag || e.button !== 0) return
    moved = false
    velocity = 0
    drag = { id: e.pointerId, x: e.clientX, y: e.clientY, time: e.timeStamp }
  }
  function move(e) {
    if (drag?.id !== e.pointerId) return
    const dx = e.clientX - drag.x,
      dy = e.clientY - drag.y
    if (!moved && Math.hypot(dx, dy) < 6) return
    if (!moved) {
      root.setPointerCapture(e.pointerId)
      setSphere(true)
      if (root.contains(document.activeElement)) document.activeElement.blur()
    }
    moved = true
    const turn = dx * 0.006
    angle += turn
    tilt -= dy * 0.006
    velocity = Math.max(-4, Math.min(4, (turn * 1000) / Math.max(10, e.timeStamp - drag.time)))
    drag = { id: e.pointerId, x: e.clientX, y: e.clientY, time: e.timeStamp }
    if (motion?.matches) draw()
  }
  function up(e) {
    if (drag?.id === e.pointerId) drag = null
  }
  function click(e) {
    if (moved && e.detail) {
      e.preventDefault()
      e.stopPropagation()
    }
  }
  function keys(e) {
    if (!['ArrowLeft', 'ArrowRight'].includes(e.key)) return
    e.preventDefault()
    const i = nodes.indexOf(e.target)
    nodes[(i + (e.key === 'ArrowRight' ? 1 : -1) + nodes.length) % nodes.length].focus({
      preventScroll: true,
    })
  }
  const mode = new MutationObserver(sync)
  mode.observe(root, { attributes: true, attributeFilter: ['data-sphere'] })
  const observer =
    window.IntersectionObserver &&
    new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting
      sync()
    })
  observer?.observe(root)
  const events = {
    pointerleave: (e) => {
      if (e.target === root && !moved) up(e)
    },
    pointerdown: down,
    pointermove: move,
    pointerup: up,
    pointercancel: up,
    lostpointercapture: up,
    click,
    keydown: keys,
  }
  for (const [type, handler] of Object.entries(events)) root.addEventListener(type, handler, true)
  compact?.addEventListener('change', sync)
  motion?.addEventListener('change', sync)
  document.addEventListener('visibilitychange', sync)
  sync()
  return () => {
    mode.disconnect()
    observer?.disconnect()
    cancelAnimationFrame(frame)
    compact?.removeEventListener('change', sync)
    motion?.removeEventListener('change', sync)
    document.removeEventListener('visibilitychange', sync)
    for (const [type, handler] of Object.entries(events)) root.removeEventListener(type, handler, true)
  }
}
