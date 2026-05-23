/**
 * 将后端返回的 ZLM 本机绝对地址改为同源相对路径，经 Vite / Nginx 反代访问，
 * 避免页面在 localhost:3000 时请求 127.0.0.1:18080 触发跨域导致 HLS/FLV 拉不到。
 *
 * @param {string} url
 * @returns {string}
 */
export function sameOriginZlmPlayIfLocalHost(url) {
  if (!url || typeof url !== 'string') return url
  const t = url.trim()
  if (!t.startsWith('http://') && !t.startsWith('https://')) return url
  try {
    const u = new URL(t)
    const h = u.hostname.toLowerCase()
    if (h !== 'localhost' && h !== '127.0.0.1') return url
    const p = u.pathname || ''
    if (p.startsWith('/live/') || p === '/live') {
      return u.pathname + u.search + u.hash
    }
  } catch {
    /* ignore */
  }
  return url
}

/** @deprecated 使用 {@link sameOriginZlmPlayIfLocalHost} */
export function sameOriginZlmHlsIfLocalHost(url) {
  return sameOriginZlmPlayIfLocalHost(url)
}
