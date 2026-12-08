import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
} from "react";

import {
  getResources,
  getMyUploads,
  deleteResource as apiDeleteResource,
} from "../services/api";

import { useAuth } from "./AuthContext";
import { emitDataUpdate, useAutoRefresh } from "../hooks/useAutoRefresh";

const ResourceContext = createContext(null);

export function ResourceProvider({ children }) {
  const { user } = useAuth();
  const [resources, setResources] = useState([]);
  const [myUploads, setMyUploads] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const refreshResources = useCallback(async ({ silent = false } = {}) => {
    try {
      if (!silent) {
        setLoading(true);
        setError("");
      }

      const [allData, myData] = await Promise.all([
        getResources(),
        getMyUploads(),
      ]);

      setResources(Array.isArray(allData) ? allData : []);
      setMyUploads(Array.isArray(myData) ? myData : []);
      setError("");
    } catch (err) {
      if (!silent) {
        setError(err.message || "Unable to load resources.");
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    if (user) {
      refreshResources();
    } else {
      setResources([]);
      setMyUploads([]);
      setError("");
    }
  }, [user, refreshResources]);

  useAutoRefresh(
    () => refreshResources({ silent: true }),
    { intervalMs: 12000, scopes: ["resources"], enabled: Boolean(user) }
  );

  const addResource = useCallback(async (resource) => {
    await refreshResources();
    emitDataUpdate(["resources"]);
    return resource;
  }, [refreshResources]);

  const removeResource = useCallback(async (id) => {
    await apiDeleteResource(id);
    await refreshResources({ silent: true });
    emitDataUpdate(["resources"]);
  }, [refreshResources]);

  const value = useMemo(
    () => ({
      resources,
      myUploads,
      loading,
      error,
      refreshResources,
      addResource,
      deleteResource: removeResource,
    }),
    [resources, myUploads, loading, error, refreshResources, addResource, removeResource]
  );

  return (
    <ResourceContext.Provider value={value}>
      {children}
    </ResourceContext.Provider>
  );
}

export function useResources() {
  const context = useContext(ResourceContext);

  if (!context) {
    throw new Error("useResources must be used inside a ResourceProvider");
  }

  return context;
}
