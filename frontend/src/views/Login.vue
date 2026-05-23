<template>
  <div class="login-container">
    <div class="login-box">
      <h1 class="system-title">全景视频系统</h1>
      <p class="system-subtitle">Panoramic Video System V2.0</p>
      <el-form ref="loginFormRef" :model="loginForm" :rules="rules" class="login-form">
        <el-form-item prop="username">
          <el-input
            v-model="loginForm.username"
            placeholder="请输入用户名"
            prefix-icon="User"
            size="large"
          />
        </el-form-item>
        <el-form-item prop="password">
          <el-input
            v-model="loginForm.password"
            type="password"
            placeholder="请输入密码"
            prefix-icon="Lock"
            size="large"
            @keyup.enter="handleLogin"
          />
        </el-form-item>
        <el-form-item>
          <el-button
            type="primary"
            size="large"
            :loading="loading"
            class="login-button"
            @click="handleLogin"
          >
            登录
          </el-button>
        </el-form-item>
      </el-form>
      <div class="login-tip">
        <p>管理员: admin / admin123；操作人员: user / user123</p>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAppStore } from '@/store'
import { ElMessage } from 'element-plus'
import { login as loginApi } from '@/api/auth'

const router = useRouter()
const route = useRoute()
const appStore = useAppStore()

const loginFormRef = ref(null)
const loading = ref(false)

const loginForm = reactive({
  username: 'admin',
  password: 'admin123'
})

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const handleLogin = async () => {
  if (!loginFormRef.value) return
  try {
    await loginFormRef.value.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    const res = await loginApi({
      username: loginForm.username,
      password: loginForm.password
    })
    const raw = res.data?.token
    if (!raw) {
      ElMessage.error('登录响应异常')
      return
    }
    const bearer = raw.startsWith('Bearer ') ? raw : `Bearer ${raw}`
    appStore.setToken(bearer)
    appStore.setUserInfo({
      username: res.data?.username || loginForm.username,
      role: res.data?.role || 'user'
    })
    ElMessage.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
    router.push(redirect && redirect.startsWith('/') ? redirect : '/dashboard')
  } catch {
    /* 错误信息由 axios 拦截器提示 */
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-container {
  width: 100%;
  height: 100vh;
  display: flex;
  justify-content: center;
  align-items: center;
  background: linear-gradient(135deg, #010710 0%, #051525 50%, #030c18 100%);
  position: relative;
  overflow: hidden;
}

.login-container::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background:
    radial-gradient(ellipse at 20% 30%, rgba(0, 180, 224, 0.08) 0%, transparent 50%),
    radial-gradient(ellipse at 80% 70%, rgba(0, 100, 160, 0.06) 0%, transparent 50%);
  pointer-events: none;
}

.login-box {
  width: 420px;
  padding: 48px 40px;
  background: rgba(2, 12, 24, 0.92);
  border-radius: 12px;
  border: 1px solid rgba(0, 180, 224, 0.2);
  box-shadow:
    0 8px 32px rgba(0, 0, 0, 0.4),
    0 0 60px rgba(0, 180, 224, 0.08),
    inset 0 1px 0 rgba(255, 255, 255, 0.03);
  backdrop-filter: blur(10px);
  position: relative;
  z-index: 1;
}

.system-title {
  text-align: center;
  color: #00e5ff;
  font-size: 26px;
  font-weight: 600;
  margin-bottom: 8px;
  letter-spacing: 0.06em;
  text-shadow: 0 0 20px rgba(0, 229, 255, 0.3);
}

.system-subtitle {
  text-align: center;
  color: rgba(200, 212, 232, 0.6);
  font-size: 13px;
  margin-bottom: 36px;
  letter-spacing: 0.04em;
}

.login-form {
  margin-top: 24px;
}

.login-button {
  width: 100%;
  height: 44px;
  font-size: 15px;
  font-weight: 500;
  letter-spacing: 0.04em;
  background: linear-gradient(90deg, #00b4e0 0%, #0090b8 100%);
  border: none;
  border-radius: 6px;
  transition: all 0.3s;
}

.login-button:hover {
  background: linear-gradient(90deg, #00c5eb 0%, #00a0c8 100%);
  box-shadow: 0 4px 16px rgba(0, 180, 224, 0.35);
  transform: translateY(-1px);
}

.login-tip {
  margin-top: 20px;
  text-align: center;
  color: rgba(200, 212, 232, 0.4);
  font-size: 12px;
}
</style>
