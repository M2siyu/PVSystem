import { createRouter, createWebHistory } from 'vue-router'
import { useAppStore } from '@/store'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue')
  },
  {
    path: '/',
    component: () => import('@/views/Layout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/Dashboard.vue'),
        meta: { title: '系统概览' }
      },
      {
        path: 'video/device',
        name: 'VideoDevice',
        component: () => import('@/views/VideoDevice.vue'),
        meta: { title: '视频采集管理' }
      },
      {
        path: 'processing/distortion',
        name: 'DistortionDemo',
        component: () => import('@/views/DistortionDemo.vue'),
        meta: { title: '畸变校正处理' }
      },
      {
        path: 'processing/fusion',
        name: 'FusionDemo',
        component: () => import('@/views/VideoFusionDemo.vue'),
        meta: { title: '视频融合拼接', keepAlive: true }
      },
      {
        path: 'fusion/plan',
        name: 'FusionPlan',
        component: () => import('@/views/FusionPlan.vue'),
        meta: { title: '融合方案配置', requiresAdmin: true }
      },
      {
        path: 'fusion/switch',
        name: 'FusionSwitch',
        component: () => import('@/views/FusionSwitch.vue'),
        meta: { title: '融合方案切换', requiresAdmin: true }
      },
      {
        path: 'fusion/coordinate-log',
        name: 'FusionCoordinateApiLog',
        component: () => import('@/views/FusionCoordinateApiLog.vue'),
        meta: { title: '融合坐标API日志', requiresAdmin: true }
      },
      {
        path: 'stream/distribution',
        name: 'StreamDistribution',
        component: () => import('@/views/StreamDistribution.vue'),
        meta: { title: '视频流分发', keepAlive: true }
      },
      {
        path: 'monitor/device',
        name: 'DeviceMonitor',
        component: () => import('@/views/DeviceMonitor.vue'),
        meta: { title: '设备状态监控', requiresAdmin: true }
      },
      {
        path: 'annotation/alarm',
        name: 'AnnotationAlarm',
        component: () => import('@/views/AnnotationAlarm.vue'),
        meta: { title: '设备标注与告警' }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to, _from, next) => {
  const store = useAppStore()
  const publicPaths = ['/login']
  if (!store.token && !publicPaths.includes(to.path)) {
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }
  if (store.token && to.path === '/login') {
    next('/dashboard')
    return
  }
  if (to.matched.some((r) => r.meta.requiresAdmin) && store.userInfo?.role !== 'admin') {
    next('/dashboard')
    return
  }
  next()
})

export default router
