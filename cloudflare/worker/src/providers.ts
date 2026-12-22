import { SupabaseAuthenticator } from "./auth";
import type { CloudAuthenticator } from "./auth";
import type { WorkerEnv } from "./env";
import { SupabaseMetadataProvider } from "./metadata";
import type { CloudMetadataProvider } from "./metadata";
import { R2PdfStorageProvider } from "./storage";
import type { PdfStorageProvider } from "./storage";

export interface CloudProviders {
  auth: CloudAuthenticator;
  metadata: CloudMetadataProvider;
  pdfStorage: PdfStorageProvider;
}

export function createCloudProviders(env: WorkerEnv): CloudProviders {
  return {
    auth: new SupabaseAuthenticator(env.SUPABASE_URL, env.SUPABASE_PUBLISHABLE_KEY),
    metadata: new SupabaseMetadataProvider(env),
    pdfStorage: new R2PdfStorageProvider(env.PDF_BUCKET),
  };
}
