<template>
  <el-container class="layout-container" direction="horizontal">
    <el-aside :width="collapsed ? '64px' : '220px'" class="aside">
      <div class="logo">
        <span v-if="!collapsed">全景视频系统</span>
        <span v-else>PV</span>
      </div>
      <el-menu
        :default-active="activeMenu"
        :collapse="collapsed"
        background-color="#0d1a2d"
        text-color="#8b9dc3"
        active-text-color="#409eff"
        :unique-opened="true"
      >
        <el-menu-item index="/dashboard" @click="onMenuItemClick">
          <el-icon><Odometer /></el-icon>
          <template #title>系统概览</template>
        </el-menu-item>
        <el-menu-item index="/video/device" @click="onMenuItemClick">
          <el-icon><VideoCamera /></el-icon>
          <template #title>视频采集与管理</template>
        </el-menu-item>
        <el-menu-item index="/processing/distortion" @click="onMenuItemClick">
          <el-icon><Aim /></el-icon>
          <template #title>畸变校正处理</template>
        </el-menu-item>
        <el-menu-item index="/processing/fusion" @click="onMenuItemClick">
          <el-icon><Grid /></el-icon>
          <template #title>视频融合拼接</template>
        </el-menu-item>
        <el-menu-item v-if="isAdmin" index="/fusion/plan" @click="onMenuItemClick">
          <el-icon><Setting /></el-icon>
          <template #title>融合方案配置</template>
        </el-menu-item>
        <el-menu-item v-if="isAdmin" index="/fusion/switch" @click="onMenuItemClick">
          <el-icon><Switch /></el-icon>
          <template #title>融合方案切换</template>
        </el-menu-item>
        <el-menu-item v-if="isAdmin" index="/fusion/coordinate-log" @click="onMenuItemClick">
          <el-icon><Document /></el-icon>
          <template #title>融合坐标API日志</template>
        </el-menu-item>
        <el-menu-item index="/stream/distribution" @click="onMenuItemClick">
          <el-icon><VideoPlay /></el-icon>
          <template #title>视频流分发</template>
        </el-menu-item>
        <el-menu-item v-if="isAdmin" index="/monitor/device" @click="onMenuItemClick">
          <el-icon><Monitor /></el-icon>
          <template #title>设备状态监控</template>
        </el-menu-item>
        <el-menu-item index="/annotation/alarm" @click="onMenuItemClick">
          <el-icon><Bell /></el-icon>
          <template #title>设备标注与告警</template>
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <div class="header-left">
          <el-icon class="collapse-icon" @click="toggleCollapsed">
            <Fold v-if="!collapsed" />
            <Expand v-else />
          </el-icon>
        </div>
        <div class="header-right">
          <span class="version">V2.0</span>
          <el-dropdown @command="handleCommand">
            <span class="user-info">
              <el-icon><User /></el-icon>
              <span>{{ appStore.userInfo?.username || '用户' }}（{{ appStore.userInfo?.role === 'admin' ? '管理员' : '操作员' }}）</span>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main class="main-content">
        <router-view :key="route.fullPath" />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAppStore } from '@/store'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()

const isAdmin = computed(() => appStore.userInfo?.role === 'admin')

/** 与路由同步；去掉末尾斜杠避免与 menu index 不一致 */
const activeMenu = computed(() => {
  const p = route.path
  return p.length > 1 && p.endsWith('/') ? p.slice(0, -1) : p
})

/**
 * 使用 menu-item 的 click 事件跳转（payload 为项对象）。
 * 部分环境下仅依赖 el-menu 的 @select 不可靠，导致从概览页无法离开。
 */
const onMenuItemClick = (item) => {
  const path = item?.index
  if (typeof path !== 'string' || !path) return
  if (path === activeMenu.value) return
  router.push(path).catch(() => {})
}

const collapsed = computed(() => appStore.collapsed)

const toggleCollapsed = () => {
  appStore.toggleCollapsed()
}

const handleCommand = (command) => {
  if (command === 'logout') {
    appStore.logout()
    router.push('/login')
  }
}
</script>

<style scoped>
.layout-container {
  height: 100vh;
}

.aside {
  position: relative;
  z-index: 100;
  flex-shrink: 0;
  background-color: #0d1a2d;
  transition: width 0.3s;
}

.logo {
  height: 60px;
  line-height: 60px;
  text-align: center;
  color: #409eff;
  font-size: 18px;
  font-weight: bold;
  border-bottom: 1px solid rgba(255, 255, 255, 0.1);
}

.header {
  background-color: #0d1a2d;
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid rgba(255, 255, 255, 0.1);
}

.header-left {
  display: flex;
  align-items: center;
}

.collapse-icon {
  font-size: 20px;
  cursor: pointer;
  color: #8b9dc3;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 20px;
}

.version {
  color: #606266;
  font-size: 12px;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #e0e6ed;
  cursor: pointer;
}

.main-content {
  flex: 1;
  min-width: 0;
  overflow-x: hidden;
  background-color: #0a1628;
  padding: 20px;
}
</style>
