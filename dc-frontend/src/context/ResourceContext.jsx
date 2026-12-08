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

const ResourceContext = createContext(null);

export function ResourceProvider({ children }) {
  const { user } = useAuth();
  const [resources, setResources] = useState([]);
  const [myUploads, setMyUploads] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const refreshResources = useCallback(async () => {
    try {
      setLoading(true);
      setError("");

      const [allData, myData] = await Promise.all([
        getResources(),
        getMyUploads(),
      ]);

      setResources(Array.isArray(allData) ? allData : []);
      setMyUploads(Array.isArray(myData) ? myData : []);
    } catch (err) {
      setError(err.message || "Unable to load resources.");
    } finally {
      setLoading(false);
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

  const addResource = useCallback(async (resource) => {
    await refreshResources();
    return resource;
  }, [refreshResources]);

  const removeResource = useCallback(async (id) => {
    await apiDeleteResource(id);
    await refreshResources();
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
