export interface AuthenticatedUser {
  id: string;
}

export interface CloudAuthenticator {
  authenticate(request: Request): Promise<AuthenticatedUser | null>;
}

interface CachedAuthentication {
  expiresAt: number;
  result: Promise<AuthenticatedUser | null>;
}

const AUTH_CACHE_TTL_MS = 30_000;
const AUTH_CACHE_MAX_ENTRIES = 500;
const authCache = new Map<string, CachedAuthentication>();

export class SupabaseAuthenticator implements CloudAuthenticator {
  constructor(
    private readonly projectUrl: string,
    private readonly publishableKey: string,
  ) {}

  async authenticate(request: Request): Promise<AuthenticatedUser | null> {
    const token = request.headers.get("Authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return null;

    const cacheKey = await tokenFingerprint(token);
    const now = Date.now();
    const cached = authCache.get(cacheKey);
    if (cached && cached.expiresAt > now) {
      authCache.delete(cacheKey);
      authCache.set(cacheKey, cached);
      return cached.result;
    }
    if (cached) authCache.delete(cacheKey);

    const result = this.fetchAuthenticatedUser(token);
    authCache.set(cacheKey, { expiresAt: now + AUTH_CACHE_TTL_MS, result });
    while (authCache.size > AUTH_CACHE_MAX_ENTRIES) {
      const oldestKey = authCache.keys().next().value;
      if (oldestKey === undefined) break;
      authCache.delete(oldestKey);
    }
    try {
      return await result;
    } catch (error) {
      if (authCache.get(cacheKey)?.result === result) authCache.delete(cacheKey);
      throw error;
    }
  }

  private async fetchAuthenticatedUser(token: string): Promise<AuthenticatedUser | null> {
    const response = await fetch(`${this.projectUrl.replace(/\/$/, "")}/auth/v1/user`, {
      headers: {
        apikey: this.publishableKey,
        Authorization: `Bearer ${token}`,
      },
    });
    if (!response.ok) return null;
    const user = (await response.json()) as AuthenticatedUser;
    return user.id ? user : null;
  }
}

async function tokenFingerprint(token: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
}
