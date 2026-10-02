import { createClient } from '@supabase/supabase-js';
import { createVerdentAuth } from '@verdent/auth-js';

const isLocalHost =
  typeof window !== 'undefined' &&
  /^(localhost|127\.0\.0\.1)(:\d+)?$/.test(window.location.hostname);

// On Verdent preview/publish the same-origin BaaS proxy is used.
// Local dev falls back to the public VITE_ configuration.
const supabaseUrl = isLocalHost
  ? import.meta.env.VITE_SUPABASE_URL
  : window.location.origin;
const supabaseKey = isLocalHost
  ? import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY
  : 'verdent-baas-proxy';

if (!supabaseUrl || !supabaseKey) {
  throw new Error(
    'Supabase configuration is missing. Set VITE_SUPABASE_URL and VITE_SUPABASE_PUBLISHABLE_KEY for local development.',
  );
}

export const supabase = createClient(supabaseUrl, supabaseKey, {
  auth: {
    persistSession: true,
    autoRefreshToken: true,
    detectSessionInUrl: true,
  },
});

export const auth = createVerdentAuth({ supabase });
