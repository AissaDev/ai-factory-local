import React, { createContext, useContext, useMemo } from 'react';
import { AuthProvider as OidcAuthProvider, useAuth } from 'react-oidc-context';
import { WebStorageStateStore } from 'oidc-client-ts';

const authority = import.meta.env.VITE_OIDC_AUTHORITY?.trim();
const clientId = import.meta.env.VITE_OIDC_CLIENT_ID?.trim();

const authorityConfigured = Boolean(authority);
const clientIdConfigured = Boolean(clientId);
const oidcConfigurationError = authorityConfigured !== clientIdConfigured;

// A partially configured OIDC client must fail closed, never fall back to local mode.
export const oidcEnabled = authorityConfigured || clientIdConfigured;

const localDevelopmentAuth = {
  oidcEnabled: false,
  isLoading: false,
  isAuthenticated: true,
  activeNavigator: null,
  accessToken: null,
  profile: null,
  error: null,
  configurationError: false,
  signIn: () => {},
  signOut: () => {},
};

const AuthContext = createContext(localDevelopmentAuth);

function OidcBridge({ children }) {
  const auth = useAuth();

  const value = useMemo(() => ({
    oidcEnabled: true,
    isLoading: auth.isLoading,
    isAuthenticated: auth.isAuthenticated,
    activeNavigator: auth.activeNavigator,
    accessToken: auth.user?.access_token ?? null,
    profile: auth.user?.profile ?? null,
    error: auth.error ?? null,
    configurationError: false,
    signIn: () => auth.signinRedirect(),
    signOut: () => auth.signoutRedirect(),
  }), [
    auth.isLoading,
    auth.isAuthenticated,
    auth.activeNavigator,
    auth.user,
    auth.error,
    auth.signinRedirect,
    auth.signoutRedirect,
  ]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

function createOidcSettings() {
  const redirectUri = import.meta.env.VITE_OIDC_REDIRECT_URI
    || `${window.location.origin}/oidc/callback`;
  const postLogoutRedirectUri = import.meta.env.VITE_OIDC_POST_LOGOUT_REDIRECT_URI
    || window.location.origin;

  return {
    authority,
    client_id: clientId,
    redirect_uri: redirectUri,
    post_logout_redirect_uri: postLogoutRedirectUri,
    response_type: 'code',
    scope: import.meta.env.VITE_OIDC_SCOPE || 'openid profile email offline_access',
    automaticSilentRenew: true,
    loadUserInfo: false,
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
    onSigninCallback: () => {
      const currentUrl = new URL(window.location.href);
      ['code', 'state', 'session_state', 'iss'].forEach((key) => {
        currentUrl.searchParams.delete(key);
      });
      window.history.replaceState(
        {},
        document.title,
        `${currentUrl.pathname}${currentUrl.search}${currentUrl.hash}`,
      );
    },
  };
}

export function AppAuthProvider({ children }) {
  if (oidcConfigurationError) {
    const configurationState = {
      ...localDevelopmentAuth,
      oidcEnabled: true,
      isAuthenticated: false,
      configurationError: true,
      error: new Error(
        'VITE_OIDC_AUTHORITY et VITE_OIDC_CLIENT_ID doivent être configurés ensemble.',
      ),
    };
    return (
      <AuthContext.Provider value={configurationState}>
        {children}
      </AuthContext.Provider>
    );
  }

  if (!oidcEnabled) {
    return (
      <AuthContext.Provider value={localDevelopmentAuth}>
        {children}
      </AuthContext.Provider>
    );
  }

  return (
    <OidcAuthProvider {...createOidcSettings()}>
      <OidcBridge>{children}</OidcBridge>
    </OidcAuthProvider>
  );
}

export function useAppAuth() {
  return useContext(AuthContext);
}
