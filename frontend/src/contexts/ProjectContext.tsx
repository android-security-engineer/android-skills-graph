import React, { createContext, useContext, useState, useCallback } from 'react';
import type { Project } from '../types';
import { listProjects } from '../services/api';

interface ProjectListContextType {
  projects: Project[];
  refreshProjects: () => Promise<void>;
  loading: boolean;
  error: string | null;
}

const ProjectListContext = createContext<ProjectListContextType>({
  projects: [],
  refreshProjects: async () => {},
  loading: true,
  error: null,
});

export const useProjectList = () => useContext(ProjectListContext);

export const ProjectListProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [projects, setProjects] = useState<Project[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const refreshProjects = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await listProjects();
      setProjects(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load projects');
    } finally {
      setLoading(false);
    }
  }, []);

  return (
    <ProjectListContext.Provider value={{ projects, refreshProjects, loading, error }}>
      {children}
    </ProjectListContext.Provider>
  );
};
