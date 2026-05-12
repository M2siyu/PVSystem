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
  background: linear-gradient(135deg, #0a1628 0%, #1a365d 100%);
}

.login-box {
  width: 400px;
  padding: 40px;
  background: rgba(255, 255, 255, 0.05);
  border-radius: 12px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  box-shadow: 0 8px 32px rgba(0, 0, 0, 0.3);
}

.system-title {
  text-align: center;
  color: #409eff;
  font-size: 28px;
  margin-bottom: 8px;
}

.system-subtitle {
  text-align: center;
  color: #8b9dc3;
  font-size: 14px;
  margin-bottom: 32px;
}

.login-form {
  margin-top: 24px;
}

.login-button {
  width: 100%;
}

.login-tip {
  margin-top: 16px;
  text-align: center;
  color: #606266;
  font-size: 12px;
}
</style>
