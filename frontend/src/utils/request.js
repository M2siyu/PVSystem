import axios from 'axios'
import { ElMessage } from 'element-plus'
import { useAppStore } from '@/store'
import router from '@/router'

const request = axios.create({
  baseURL: '/api/v1',
  timeout: 30000
})

request.interceptors.request.use(
  config => {
    const appStore = useAppStore()
    if (appStore.token) {
      const t = appStore.token.trim()
      config.headers['Authorization'] = t.startsWith('Bearer ') ? t : `Bearer ${t}`
    }
    return config
  },
  error => {
    return Promise.reject(error)
  }
)

request.interceptors.response.use(
  response => {
    const res = response.data
    if (res.code !== 200) {
      if (res.code === 401) {
        const appStore = useAppStore()
        appStore.logout()
        if (router.currentRoute.value.path !== '/login') {
          router.push('/login').catch(() => {})
        }
      }
      ElMessage.error(res.message || '请求失败')
      return Promise.reject(new Error(res.message || '请求失败'))
    }
    return res
  },
  error => {
    const status = error.response?.status
    if (status === 401) {
      const appStore = useAppStore()
      appStore.logout()
      if (router.currentRoute.value.path !== '/login') {
        router.push('/login').catch(() => {})
      }
    }
    ElMessage.error(error.response?.data?.message || error.message || '网络错误')
    return Promise.reject(error)
  }
)

export default request
