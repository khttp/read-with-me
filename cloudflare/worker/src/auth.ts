export interface AuthenticatedUser {
  id: string;
}

export interface CloudAuthenticator {
  authenticate(request: Request): Promise<AuthenticatedUser | null>;
}

export class SupabaseAuthenticator implements CloudAuthenticator {
  constructor(
    private readonly projectUrl: string,
    private readonly publishableKey: string,
  ) {}

  async authenticate(request: Request): Promise<AuthenticatedUser | null> {
    const token = request.headers.get("Authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return null;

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
