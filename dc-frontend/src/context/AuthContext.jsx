import { createContext, useContext, useEffect, useState } from 'react';

import {
  login as apiLogin,
  verifyLoginWithCode as apiVerifyLoginWithCode,
  logout as apiLogout,
  getToken,
  getRefreshToken,
  tryRefreshAccessToken,
  unlockAppWithCode,
  clearAvatarBlobCache,
  getMyProfile,
  SESSION_UNLOCK_KEY,
} from '../services/api';

const AuthContext = createContext(null);
const USER_KEY = 'brainora_user';

function loadUser() {
  try {
    const saved = localStorage.getItem(USER_KEY);
    const hasSession = Boolean(getToken() || getRefreshToken());
    return saved && hasSession ? JSON.parse(saved) : null;
  } catch {
    return null;
  }
}

function loadSessionUnlocked() {
  try {
    return sessionStorage.getItem(SESSION_UNLOCK_KEY) === '1';
  } catch {
    return false;
  }
}

function isTokenExpiringSoon(token) {
  if (!token) return true;
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return true;
    const payload = JSON.parse(atob(parts[1].replace(/-/g, '+').replace(/_/g, '/')));
    if (!payload.exp) return false;
    return Date.now() >= payload.exp * 1000 - 120000;
  } catch {
    return true;
  }
}

function buildUserObject(data) {
  const institute =
    data?.campus ||
    data?.institute ||
    data?.college ||
    data?.collegeName ||
    data?.institutionName ||
    data?.institution ||
    data?.user?.campus ||
    data?.user?.institute ||
    data?.user?.college ||
    data?.user?.collegeName ||
    '';

  return {
    name: data?.name || data?.user?.name || '',
    email: data?.email || data?.user?.email || '',
    role: data?.role || data?.user?.role || '',
    campus: institute,
    mobile:
      data?.mobile ||
      data?.phone ||
      data?.user?.mobile ||
      data?.user?.phone ||
      '',
    profileImage:
      data?.avatarUrl ||
      data?.profileImage ||
      data?.user?.avatarUrl ||
      data?.user?.profileImage ||
      '',
    profileImageLarge:
      data?.avatarLargeUrl ||
      data?.user?.avatarLargeUrl ||
      data?.avatarUrl ||
      data?.profileImage ||
      data?.user?.avatarUrl ||
      data?.user?.profileImage ||
      '',
  };
}

export function AuthProvider({ children }) {
  const [user, setUser] = useState(loadUser);
  const [isUnlocked, setIsUnlocked] = useState(loadSessionUnlocked);
  const [authLoading, setAuthLoading] = useState(() => {
    const hasRefresh = Boolean(getRefreshToken());
    return Boolean(loadUser() && hasRefresh && isTokenExpiringSoon(getToken()));
  });

  useEffect(() => {
    const onUnauthorized = () => {
      setUser(null);
      setIsUnlocked(false);
    };
    window.addEventListener('brainora:unauthorized', onUnauthorized);
    return () =>
      window.removeEventListener('brainora:unauthorized', onUnauthorized);
  }, []);

  useEffect(() => {
    let active = true;
    async function restoreSession() {
      const rt = getRefreshToken();
      if (!rt) {
        if (active) setAuthLoading(false);
        return;
      }
      if (!isTokenExpiringSoon(getToken()) && loadUser()) {
        if (active) setAuthLoading(false);
        try {
          const fresh = await getMyProfile();
          if (active && fresh) {
            const u = buildUserObject(fresh);
            localStorage.setItem(USER_KEY, JSON.stringify(u));
            setUser(u);
          }
        } catch {
          // Non-fatal background sync
        }
        return;
      }
      const data = await tryRefreshAccessToken();
      if (active && data) {
        const u = buildUserObject(data);
        localStorage.setItem(USER_KEY, JSON.stringify(u));
        setUser(u);
      }
      if (active) setAuthLoading(false);
    }
    restoreSession();
    return () => {
      active = false;
    };
  }, []);

  function markSessionUnlocked() {
    try {
      sessionStorage.setItem(SESSION_UNLOCK_KEY, '1');
    } catch {
      // Ignore storage errors
    }
    setIsUnlocked(true);
  }

  async function login(credentials) {
    const data = await apiLogin(credentials);
    if (data?.requiresCode && data?.challengeToken) {
      return data;
    }
    const u = buildUserObject(data);
    localStorage.setItem(USER_KEY, JSON.stringify(u));
    setUser(u);
    markSessionUnlocked();
    return u;
  }

  async function verifyLoginWithCode(challengeToken, code) {
    const data = await apiVerifyLoginWithCode(challengeToken, code);
    const u = buildUserObject(data);
    localStorage.setItem(USER_KEY, JSON.stringify(u));
    setUser(u);
    markSessionUnlocked();
    return u;
  }

  function completeRegistration(data) {
    const u = buildUserObject(data);
    localStorage.setItem(USER_KEY, JSON.stringify(u));
    setUser(u);
    markSessionUnlocked();
    return u;
  }

  async function unlockSession(code) {
    await unlockAppWithCode(code);
    markSessionUnlocked();
  }

  function updateUser(updates) {
    setUser((current) => {
      if (!current) return current;
      const next = {
        ...current,
        name: updates.name ?? current.name,
        mobile: updates.mobile ?? current.mobile ?? '',
        profileImage:
          updates.profileImage ?? current.profileImage ?? '',
        profileImageLarge:
          updates.profileImageLarge ??
          updates.profileImage ??
          current.profileImageLarge ??
          current.profileImage ??
          '',
      };
      localStorage.setItem(USER_KEY, JSON.stringify(next));
      return next;
    });
  }

  function logout() {
    apiLogout();
    clearAvatarBlobCache();
    localStorage.removeItem(USER_KEY);
    try {
      sessionStorage.removeItem(SESSION_UNLOCK_KEY);
    } catch {
      // Ignore
    }
    setUser(null);
    setIsUnlocked(false);
  }

  return (
    <AuthContext.Provider
      value={{
        user,
        authLoading,
        isUnlocked,
        login,
        verifyLoginWithCode,
        completeRegistration,
        unlockSession,
        updateUser,
        logout,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  return useContext(AuthContext);
}
