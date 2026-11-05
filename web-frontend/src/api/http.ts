
function apiBase(): string {
  return ''
}

const APIS_PUBLIC_PREFIX = '/apis/plugins/dishes/public'
const PLUGINS_PUBLIC_PREFIX = '/plugins/dishes/public'
const PREFIX_LS_KEY = 'dishes_api_prefix'

function normalizePrefix(raw: string): string {
  return `/${raw}`.replace(/\/+$/, '').replace(/\/{2,}/g, '/')
}

function envApiPrefix(): string | null {
  const raw = import.meta.env.VITE_API_PREFIX
  if (typeof raw !== 'string' || raw.trim() === '') return null
  return normalizePrefix(raw.trim())
}

/**
 * 未设置 VITE_API_PREFIX 时：优先 /apis（免 CSRF），探测失败则回退 /plugins（兼容旧匿名 Role）。
 * 显式配置 VITE_API_PREFIX 时不做自动切换。
 */
let resolvedPrefix: string | null = envApiPrefix()
let prefixProbe: Promise<string> | null = null

function readCachedPrefix(): string | null {
  if (envApiPrefix()) return null
  try {
    const v = localStorage.getItem(PREFIX_LS_KEY)
    if (!v) return null
    const n = normalizePrefix(v)
    if (n === APIS_PUBLIC_PREFIX || n === PLUGINS_PUBLIC_PREFIX) return n
  } catch {
    // ignore
  }
  return null
}

function writeCachedPrefix(prefix: string) {
  if (envApiPrefix()) return
  try {
    localStorage.setItem(PREFIX_LS_KEY, prefix)
  } catch {
    // ignore
  }
}

function apiPrefix(): string {
  if (resolvedPrefix) return resolvedPrefix
  const cached = readCachedPrefix()
  if (cached) {
    resolvedPrefix = cached
    return cached
  }
  return APIS_PUBLIC_PREFIX
}

function looksLikeHtmlOrLogin(text: string, res: Response): boolean {
  const t = text.trim()
  if (!t) return !res.ok
  if (t.startsWith('<') || t.toLowerCase().includes('<!doctype')) return true
  try {
    const json = JSON.parse(t) as { ok?: unknown }
    return json?.ok !== true
  } catch {
    return true
  }
}

async function probePrefix(prefix: string): Promise<boolean> {
  try {
    const res = await fetch(`${apiBase()}${prefix}/access/status`, {
      method: 'GET',
      headers: withAccessHeaders({ Accept: 'application/json' }),
      credentials: 'include',
    })
    const text = await res.text()
    return !looksLikeHtmlOrLogin(text, res)
  } catch {
    return false
  }
}

async function ensureApiPrefix(): Promise<string> {
  if (envApiPrefix()) {
    resolvedPrefix = envApiPrefix()
    return resolvedPrefix as string
  }
  if (resolvedPrefix) return resolvedPrefix
  if (!prefixProbe) {
    prefixProbe = (async () => {
      const cached = readCachedPrefix()
      const order =
        cached === PLUGINS_PUBLIC_PREFIX
          ? [PLUGINS_PUBLIC_PREFIX, APIS_PUBLIC_PREFIX]
          : [APIS_PUBLIC_PREFIX, PLUGINS_PUBLIC_PREFIX]
      for (const candidate of order) {
        if (await probePrefix(candidate)) {
          resolvedPrefix = candidate
          writeCachedPrefix(candidate)
          return candidate
        }
      }
      // 都失败时仍用优先前缀，让上层抛出原始错误
      resolvedPrefix = order[0]
      return resolvedPrefix
    })()
  }
  try {
    return await prefixProbe
  } catch (e) {
    prefixProbe = null
    throw e
  }
}

/** Halo CsrfConfigurer 排除了 /api/**、/apis/**；仅非 apis 前缀才需要 CSRF。 */
function requiresCsrf(): boolean {
  const p = apiPrefix()
  return !(p.startsWith('/apis/') || p.startsWith('/api/'))
}

const ACCESS_TOKEN_KEY = 'dishes_access_token'
export class ApiError extends Error {
  readonly code?: string

  constructor(message: string, code?: string) {
    super(message)
    this.name = 'ApiError'
    this.code = code
  }
}

type ErrorCodeMessageMap = Partial<Record<string, string>>

function accessToken(): string {
  try {
    return localStorage.getItem(ACCESS_TOKEN_KEY) ?? ''
  } catch {
    return ''
  }
}

export function setAccessToken(token: string) {
  try {
    if (token.trim()) localStorage.setItem(ACCESS_TOKEN_KEY, token.trim())
    else localStorage.removeItem(ACCESS_TOKEN_KEY)
  } catch {
    // ignore
  }
}

function withAccessHeaders(init: HeadersInit): HeadersInit {
  const token = accessToken()
  if (!token) return init
  return {
    ...init,
    'X-Dishes-Access-Token': token,
  }
}

function readCookie(name: string): string {
  try {
    const source = typeof document !== 'undefined' ? document.cookie ?? '' : ''
    if (!source) return ''
    const parts = source.split(';')
    for (const p of parts) {
      const [k, ...rest] = p.trim().split('=')
      if (k === name) return decodeURIComponent(rest.join('='))
    }
    return ''
  } catch {
    return ''
  }
}

function readMeta(name: string): string {
  try {
    if (typeof document === 'undefined') return ''
    const el = document.querySelector(`meta[name="${name}"]`)
    return (el?.getAttribute('content') ?? '').trim()
  } catch {
    return ''
  }
}

/** 由 GET /csrf-metadata 写入；优先于页面注入，避免 SPA 长驻后 token 过期。 */
let csrfMetaCache: { headerName: string; token: string } | null = null

function resolveCsrf(): { headerName: string; token: string } | null {
  try {
    const c = csrfMetaCache
    const hn = (c?.headerName ?? '').trim()
    const tk = (c?.token ?? '').trim()
    if (hn && tk) return { headerName: hn, token: tk }
  } catch {
    // ignore
  }

  try {
    const fromWindow = (window as unknown as { __DISHES_CSRF__?: { headerName?: string; token?: string } })
      .__DISHES_CSRF__
    const h1 = (fromWindow?.headerName ?? '').trim()
    const t1 = (fromWindow?.token ?? '').trim()
    if (h1 && t1) return { headerName: h1, token: t1 }
  } catch {
    // ignore
  }

  const h2 = readMeta('dishes-csrf-header')
  const t2 = readMeta('dishes-csrf-token')
  if (h2 && t2) return { headerName: h2, token: t2 }

  const token =
    readCookie('XSRF-TOKEN') || readCookie('CSRF-TOKEN') || readCookie('X-CSRF-TOKEN')
  if (token) return { headerName: 'X-XSRF-TOKEN', token }

  return null
}

function clearCsrfState() {
  csrfMetaCache = null
  csrfWarmChain = null
  try {
    const w = window as unknown as { __DISHES_CSRF__?: { headerName?: string; token?: string } }
    if (w.__DISHES_CSRF__) w.__DISHES_CSRF__ = undefined
  } catch {
    // ignore
  }
}

async function loadCsrfMetadata(): Promise<void> {
  const base = apiBase()
  const prefix = apiPrefix()
  const res = await fetch(`${base}${prefix}/csrf-metadata`, {
    method: 'GET',
    headers: withAccessHeaders({ Accept: 'application/json' }),
    credentials: 'include',
  })
  const text = await res.text()
  let json: unknown
  try {
    json = JSON.parse(text) as unknown
  } catch {
    return
  }
  if (typeof json !== 'object' || json === null || (json as { ok?: unknown }).ok !== true) return
  const data = (json as { data?: unknown }).data
  if (typeof data !== 'object' || data === null) return
  const headerName = String((data as { headerName?: unknown }).headerName ?? '').trim()
  const token = String((data as { token?: unknown }).token ?? '').trim()
  if (headerName && token) csrfMetaCache = { headerName, token }
}

/** 仅 /plugins 前缀需要：拉取 CSRF，避免 Spring Security 返回 403 text/plain。 */
let csrfWarmChain: Promise<void> | null = null

async function ensureCsrfForPost(forceRefresh = false): Promise<void> {
  if (!requiresCsrf()) return
  if (forceRefresh) {
    clearCsrfState()
  } else if (resolveCsrf()) {
    return
  }
  if (!csrfWarmChain) {
    csrfWarmChain = (async () => {
      await loadCsrfMetadata()
      if (resolveCsrf()) return
      const base = apiBase()
      const prefix = apiPrefix()
      await fetch(`${base}${prefix}/access/status`, {
        method: 'GET',
        headers: withAccessHeaders({ Accept: 'application/json' }),
        credentials: 'include',
      })
      await loadCsrfMetadata()
    })()
  }
  try {
    await csrfWarmChain
  } catch (e) {
    csrfWarmChain = null
    throw e
  }
}

function applyCsrfHeaders(headers: Record<string, string>) {
  const csrf = resolveCsrf()
  if (!csrf) return
  headers[csrf.headerName] = csrf.token
  if (csrf.headerName !== 'X-XSRF-TOKEN') {
    headers['X-XSRF-TOKEN'] = csrf.token
  }
}

export async function apiGet<T>(path: string): Promise<T> {
  await ensureApiPrefix()
  const base = apiBase()
  const prefix = apiPrefix()
  const res = await fetch(`${base}${prefix}${path}`, {
    headers: withAccessHeaders({ Accept: 'application/json' }),
    credentials: 'include',
  })
  const { json, parseNote } = await readJsonBody(res)

  if (!res.ok || !isOkEnvelope(json)) {
    throw toApiError(res, json, parseNote)
  }

  return (json as { data: T }).data
}

export async function apiPost<T>(path: string, body: unknown): Promise<T> {
  await ensureApiPrefix()
  if (requiresCsrf()) {
    await ensureCsrfForPost(false)
    if (!resolveCsrf()) {
      throw new ApiError(
        '无法获取 CSRF：请允许本站 Cookie，并确保请求使用 credentials: include（不要用 omit）',
        'CSRF_MISSING',
      )
    }
  }

  const first = await postOnce<T>(path, body)
  if (first.ok) return first.data

  // CSRF 失效时 Spring 常返回 403 + 纯文本；刷新 token 后重试一次
  if (requiresCsrf() && isCsrfLikeFailure(first.res, first.parseNote, first.rawHint)) {
    await ensureCsrfForPost(true)
    if (!resolveCsrf()) {
      throw new ApiError('CSRF 已失效且无法刷新，请刷新页面后重试', 'CSRF_EXPIRED')
    }
    const second = await postOnce<T>(path, body)
    if (second.ok) return second.data
    throw toApiError(second.res, second.json, second.parseNote)
  }

  throw toApiError(first.res, first.json, first.parseNote)
}

async function postOnce<T>(
  path: string,
  body: unknown,
): Promise<
  | { ok: true; data: T }
  | { ok: false; res: Response; json: unknown; parseNote?: string; rawHint?: string }
> {
  const base = apiBase()
  const prefix = apiPrefix()
  const headers: Record<string, string> = {
    ...(withAccessHeaders({
      Accept: 'application/json',
      'Content-Type': 'application/json',
    }) as Record<string, string>),
  }
  if (requiresCsrf()) applyCsrfHeaders(headers)

  const res = await fetch(`${base}${prefix}${path}`, {
    method: 'POST',
    headers,
    body: JSON.stringify(body),
    credentials: 'include',
  })
  const { json, parseNote, rawHint } = await readJsonBody(res)

  if (!res.ok || !isOkEnvelope(json)) {
    return { ok: false, res, json, parseNote, rawHint }
  }
  return { ok: true, data: (json as { data: T }).data }
}

function isCsrfLikeFailure(res: Response, parseNote?: string, rawHint?: string): boolean {
  if (res.status === 403) return true
  const blob = `${parseNote ?? ''} ${rawHint ?? ''}`.toLowerCase()
  return (
    blob.includes('csrf') ||
    blob.includes('an expected csrf') ||
    blob.includes('invalid csrf')
  )
}

function isOkEnvelope(v: unknown): v is { ok: true; data: unknown } {
  return typeof v === 'object' && v !== null && (v as { ok?: unknown }).ok === true
}

async function readJsonBody(res: Response): Promise<{
  json: unknown
  parseNote?: string
  rawHint?: string
}> {
  const text = await res.text()
  if (!text.trim()) {
    return {
      json: {},
      parseNote: describeNonJson(res, '响应体为空'),
    }
  }
  try {
    return { json: JSON.parse(text) as unknown }
  } catch {
    const trimmed = text.trim()
    const lower = trimmed.toLowerCase()
    let hint: string
    if (trimmed.startsWith('<') || lower.includes('<!doctype')) {
      hint = '收到 HTML 而非 JSON，多为未登录或接口无匿名访问权限'
    } else if (lower.includes('csrf')) {
      hint = 'CSRF 校验失败，请刷新页面后重试'
    } else if (res.status === 403) {
      hint = '请求被拒绝（403），常见于 CSRF 失效或权限不足'
    } else if (res.status >= 502 && res.status <= 504) {
      hint = `网关错误（${res.status}），请稍后重试`
    } else {
      hint = `响应不是合法 JSON（HTTP ${res.status}）`
    }
    return { json: {}, parseNote: hint, rawHint: trimmed.slice(0, 160) }
  }
}

function describeNonJson(res: Response, fallback: string): string {
  if (res.status === 403) return '请求被拒绝（403），常见于 CSRF 失效或权限不足'
  if (res.status >= 502 && res.status <= 504) return `网关错误（${res.status}），请稍后重试`
  if (!res.ok) return `请求失败（HTTP ${res.status}）${fallback ? `：${fallback}` : ''}`
  return fallback
}

function resolveApiErrorMessage(res: Response, json: unknown, parseNote?: string): string {
  if (
    typeof json === 'object' &&
    json !== null &&
    'message' in json &&
    typeof (json as { message: unknown }).message === 'string' &&
    (json as { message: string }).message.trim() !== ''
  ) {
    return (json as { message: string }).message
  }
  if (parseNote) {
    return parseNote
  }
  return res.statusText || '请求失败'
}

function resolveApiErrorCode(json: unknown): string | undefined {
  if (
    typeof json === 'object' &&
    json !== null &&
    'code' in json &&
    typeof (json as { code: unknown }).code === 'string'
  ) {
    return (json as { code: string }).code
  }
  return undefined
}

function toApiError(res: Response, json: unknown, parseNote?: string): ApiError {
  return new ApiError(resolveApiErrorMessage(res, json, parseNote), resolveApiErrorCode(json))
}

export function getApiErrorMessage(
  error: unknown,
  fallback: string,
  codeMessageMap?: ErrorCodeMessageMap,
): string {
  if (error instanceof ApiError) {
    if (error.code && codeMessageMap?.[error.code]) return codeMessageMap[error.code] as string
    return error.message || fallback
  }
  if (error instanceof Error) return error.message || fallback
  return fallback
}
