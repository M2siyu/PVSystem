import * as THREE from 'three'
import { OrbitControls } from 'three/addons/controls/OrbitControls.js'

/**
 * 低多边形厂房 + 地面/远景，融合全景映射到正门与侧窗（VideoTexture 绑定同一 video 元素）。
 * @param {{ container: HTMLElement; getVideo: () => HTMLVideoElement | null | undefined }} opts
 * @returns {{ dispose: () => void; resize: () => void; clearPlayback: () => void; ensureVideoTexture: () => void }}
 */
export function createFusionDigitalTwinScene(opts) {
  const { container, getVideo } = opts
  if (!container) {
    return { dispose() {}, resize() {}, clearPlayback() {}, ensureVideoTexture() {} }
  }

  const scene = new THREE.Scene()
  scene.background = new THREE.Color(0xb9dff5)
  scene.fog = new THREE.Fog(0xd4ecfb, 32, 130)

  const camera = new THREE.PerspectiveCamera(48, 1, 0.12, 220)
  camera.position.set(24, 11, 28)

  const renderer = new THREE.WebGLRenderer({ antialias: true, alpha: false, powerPreference: 'high-performance' })
  renderer.setPixelRatio(Math.min(typeof window !== 'undefined' ? window.devicePixelRatio || 1 : 1, 2))
  if ('outputColorSpace' in renderer) {
    renderer.outputColorSpace = THREE.SRGBColorSpace
  }
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 1.08
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = THREE.PCFSoftShadowMap
  renderer.domElement.style.width = '100%'
  renderer.domElement.style.height = '100%'
  renderer.domElement.style.display = 'block'
  container.appendChild(renderer.domElement)

  const controls = new OrbitControls(camera, renderer.domElement)
  controls.target.set(0, 2.4, 0)
  controls.enableDamping = true
  controls.dampingFactor = 0.07
  controls.minDistance = 15
  controls.maxDistance = 78
  controls.maxPolarAngle = Math.PI / 2 - 0.06
  controls.minPolarAngle = 0.18
  controls.screenSpacePanning = true

  const amb = new THREE.AmbientLight(0xffffff, 0.44)
  scene.add(amb)
  const sun = new THREE.DirectionalLight(0xfff2dd, 1.0)
  sun.position.set(-22, 32, 18)
  sun.castShadow = true
  sun.shadow.mapSize.set(1024, 1024)
  sun.shadow.bias = -0.0003
  sun.shadow.camera.near = 4
  sun.shadow.camera.far = 95
  sun.shadow.camera.left = -36
  sun.shadow.camera.right = 36
  sun.shadow.camera.top = 32
  sun.shadow.camera.bottom = -10
  scene.add(sun)
  const fill = new THREE.DirectionalLight(0xc8dcff, 0.2)
  fill.position.set(16, 12, -20)
  scene.add(fill)

  const groundGeo = new THREE.PlaneGeometry(260, 260)
  const groundMat = new THREE.MeshStandardMaterial({ color: 0xa0805c, roughness: 0.96, metalness: 0 })
  const ground = new THREE.Mesh(groundGeo, groundMat)
  ground.rotation.x = -Math.PI / 2
  ground.receiveShadow = true
  scene.add(ground)

  const pathGeo = new THREE.PlaneGeometry(3.2, 62)
  const pathMat = new THREE.MeshStandardMaterial({ color: 0x4a4238, roughness: 0.94 })
  const path = new THREE.Mesh(pathGeo, pathMat)
  path.rotation.x = -Math.PI / 2
  path.position.set(0, 0.015, -14)
  path.receiveShadow = true
  scene.add(path)

  const wallMat = new THREE.MeshStandardMaterial({
    color: 0xa0a8b2,
    roughness: 0.9,
    metalness: 0.05,
    flatShading: true
  })
  const roofMat = new THREE.MeshStandardMaterial({
    color: 0x6f7784,
    roughness: 0.88,
    metalness: 0.1,
    flatShading: true
  })

  const building = new THREE.Group()
  const hw = 8
  const hd = 5

  function addBox(w, h, d, x, y, z, mat) {
    const g = new THREE.BoxGeometry(w, h, d)
    const m = new THREE.Mesh(g, mat)
    m.position.set(x, y, z)
    m.castShadow = true
    m.receiveShadow = true
    building.add(m)
    return m
  }

  addBox(16, 5, 0.38, 0, 2.5, -hd, wallMat)
  addBox(0.38, 5, 10, -hw, 2.5, 0, wallMat)
  addBox(0.38, 5, 10, hw, 2.5, 0, wallMat)
  const postW = 2.05
  addBox(postW, 5, 0.42, -hw + postW / 2, 2.5, hd, wallMat)
  addBox(postW, 5, 0.42, hw - postW / 2, 2.5, hd, wallMat)
  addBox(16 - postW * 2, 1.05, 0.42, 0, 4.52, hd, wallMat)
  addBox(16.6, 0.42, 10.5, 0, 5.2, 0, roofMat)

  scene.add(building)

  function makePlaceholderScreenTexture() {
    const c = document.createElement('canvas')
    c.width = 4
    c.height = 4
    const ctx = c.getContext('2d')
    if (ctx) {
      ctx.fillStyle = '#1e2430'
      ctx.fillRect(0, 0, 4, 4)
    }
    const t = new THREE.CanvasTexture(c)
    t.minFilter = THREE.LinearFilter
    t.magFilter = THREE.LinearFilter
    return t
  }

  const videoEl = getVideo()
  let screenTex
  if (videoEl) {
    screenTex = new THREE.VideoTexture(videoEl)
    screenTex.minFilter = THREE.LinearFilter
    screenTex.magFilter = THREE.LinearFilter
    if ('colorSpace' in screenTex) {
      screenTex.colorSpace = THREE.SRGBColorSpace
    }
  } else {
    screenTex = makePlaceholderScreenTexture()
  }

  const screenMat = new THREE.MeshBasicMaterial({
    map: screenTex,
    toneMapped: false
  })

  const doorGeo = new THREE.PlaneGeometry(11.2, 3.9)
  const doorMesh = new THREE.Mesh(doorGeo, screenMat)
  doorMesh.position.set(0, 1.92, hd + 0.07)
  building.add(doorMesh)

  const winGeo = new THREE.PlaneGeometry(2.35, 1.45)
  const winMesh = new THREE.Mesh(winGeo, screenMat)
  winMesh.position.set(hw + 0.07, 2.7, 1.1)
  winMesh.rotation.y = -Math.PI / 2
  building.add(winMesh)

  function addTree(x, z) {
    const trunk = new THREE.Mesh(
      new THREE.CylinderGeometry(0.1, 0.13, 0.75, 6),
      new THREE.MeshStandardMaterial({ color: 0x5c4a36, flatShading: true })
    )
    trunk.position.set(x, 0.38, z)
    trunk.castShadow = true
    const crown = new THREE.Mesh(
      new THREE.ConeGeometry(0.48, 1.25, 7),
      new THREE.MeshStandardMaterial({ color: 0x3f8f5a, flatShading: true })
    )
    crown.position.set(x, 1.2, z)
    crown.castShadow = true
    scene.add(trunk)
    scene.add(crown)
  }
  const treeZ = [-7, -10, -13, -16]
  treeZ.forEach((z, i) => {
    addTree(-4.2 - (i % 2) * 0.4, z)
    addTree(4.5 + (i % 2) * 0.35, z - 0.5)
  })

  const tower = new THREE.Group()
  const tw = new THREE.Mesh(new THREE.BoxGeometry(1.35, 11, 1.35), wallMat)
  tw.position.set(0, 5.5, 0)
  tw.castShadow = true
  tower.add(tw)
  const tb = new THREE.Mesh(new THREE.BoxGeometry(2.4, 1.35, 2.4), roofMat)
  tb.position.set(0, 0.68, 0)
  tb.castShadow = true
  tower.add(tb)
  tower.position.set(-5.5, 0, -36)
  scene.add(tower)

  let raf = 0
  const tick = () => {
    raf = requestAnimationFrame(tick)
    if (screenTex && screenTex.isVideoTexture) {
      screenTex.needsUpdate = true
    }
    controls.update()
    renderer.render(scene, camera)
  }
  tick()

  const resize = () => {
    const w = Math.max(1, container.clientWidth)
    const h = Math.max(1, container.clientHeight)
    camera.aspect = w / h
    camera.updateProjectionMatrix()
    renderer.setSize(w, h, false)
  }
  resize()
  const ro = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(resize) : null
  if (ro) ro.observe(container)

  const dispose = () => {
    cancelAnimationFrame(raf)
    ro?.disconnect()
    controls.dispose()
    try {
      container.removeChild(renderer.domElement)
    } catch (e) {
      /* ignore */
    }

    const disposedMats = new Set()
    scene.traverse((o) => {
      if (o.geometry) o.geometry.dispose()
      if (o.material) {
        const mats = Array.isArray(o.material) ? o.material : [o.material]
        mats.forEach((m) => {
          if (!m || disposedMats.has(m)) return
          disposedMats.add(m)
          if (m.map) m.map.dispose()
          m.dispose()
        })
      }
    })
    renderer.dispose()
  }

  /** 停止拉流后关闭门/窗上的画面（避免 VideoTexture 冻结在最后一帧） */
  const clearPlayback = () => {
    if (screenTex && screenTex.isVideoTexture) {
      screenTex.dispose()
    }
    screenTex = makePlaceholderScreenTexture()
    screenMat.map = screenTex
    screenMat.needsUpdate = true
  }

  /** 再次开始播放前：若当前为占位图则重新绑定到 video 元素 */
  const ensureVideoTexture = () => {
    const el = getVideo()
    if (!el) return
    if (screenTex && screenTex.isVideoTexture && screenTex.image === el) {
      return
    }
    if (screenTex) {
      screenTex.dispose()
    }
    const vt = new THREE.VideoTexture(el)
    vt.minFilter = THREE.LinearFilter
    vt.magFilter = THREE.LinearFilter
    if ('colorSpace' in vt) {
      vt.colorSpace = THREE.SRGBColorSpace
    }
    screenTex = vt
    screenMat.map = screenTex
    screenMat.needsUpdate = true
  }

  return { dispose, resize, clearPlayback, ensureVideoTexture }
}
