import {
  Routes,
  Route,
  Navigate,
  useNavigate,
  Outlet,
} from "react-router-dom";

import { useAuth } from "./context/AuthContext";
import { ResourceProvider, useResources } from "./context/ResourceContext";
import { emitDataUpdate } from "./hooks/useAutoRefresh";
import { RatingProvider } from "./context/RatingContext";
import { NotificationProvider } from "./context/NotificationContext";
import AppLayout from "./components/AppLayout";
import AppLockScreen from "./components/AppLockScreen";
import BrandMark from "./components/BrandMark";
import LearnSubjectPage from "./pages/LearnSubjectPage";
import LearnBeyondPage from "./pages/LearnBeyondPage";
import LoginPage from "./pages/LoginPage";
import RegisterPage from "./pages/RegisterPage";
import HomePage from "./pages/HomePage";
import ComingSoonPage from "./pages/ComingSoonPage";
import DashboardPage from "./pages/DashboardPage";
import ProfilePage from "./pages/ProfilePage";
import NotificationsPage from "./pages/NotificationsPage";
import UploadResourcePage from "./pages/UploadResourcePage";
import LearnPage from "./pages/LearnPage";
import TrackPage from "./pages/TrackPage";
import ResourcesPage from "./pages/ResourcesPage";
import ChatPage from "./pages/ChatPage";
import SparkAiPage from "./pages/SparkAiPage";
import GroupsPage from "./pages/GroupsPage";
import NotesPage from "./pages/NotesPage";
import RemindersPage from "./pages/RemindersPage";
import ReminderActionPage from "./pages/ReminderActionPage";

function ProtectedLayout() {
  const { user, authLoading, isUnlocked } = useAuth();

  if (authLoading) {
    return (
      <div className="app-lock-page">
        <div className="app-lock-card">
          <div className="app-lock-brand">
            <BrandMark size="lg" />
          </div>
          <p className="app-lock-subtitle">Restoring your workspace session...</p>
        </div>
      </div>
    );
  }

  if (!user) {
    return <Navigate to="/login" replace />;
  }

  if (!isUnlocked) {
    return <AppLockScreen />;
  }

  return (
    <ResourceProvider>
      <RatingProvider>
        <NotificationProvider>
          <AppLayout>
            <Outlet />
          </AppLayout>
        </NotificationProvider>
      </RatingProvider>
    </ResourceProvider>
  );
}

function UploadResourceRoute() {
  const navigate = useNavigate();
  const { refreshResources } = useResources();

  async function handleUpload() {
    await refreshResources();
    emitDataUpdate(["resources"]);
  }

  return (
    <UploadResourcePage
      onUpload={handleUpload}
      onCancel={() => navigate("/learn")}
    />
  );
}

function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route path="/reminders/done" element={<ReminderActionPage />} />

      <Route
        path="/forgot-password"
        element={<ComingSoonPage title="Forgot password" />}
      />

      <Route element={<ProtectedLayout />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/dashboard" element={<DashboardPage title="Dashboard" />} />
        <Route path="/profile" element={<ProfilePage title="Profile" />} />

        <Route path="/learn" element={<LearnPage />} />
        <Route path="/learn/subject" element={<LearnSubjectPage />} />
        <Route path="/learn/beyond" element={<LearnBeyondPage />} />
        <Route path="/resources" element={<Navigate to="/learn" replace />} />
        <Route path="/upload" element={<UploadResourceRoute />} />

        <Route path="/chat" element={<ChatPage />} />
        <Route path="/spark-ai" element={<SparkAiPage />} />
        <Route path="/recile-ai" element={<Navigate to="/spark-ai" replace />} />
        <Route path="/groups" element={<GroupsPage />} />
        <Route path="/groups/join/:inviteCode" element={<GroupsPage />} />
        <Route path="/groups/:groupId" element={<GroupsPage />} />
        <Route path="/notes" element={<NotesPage />} />
        <Route path="/reminders" element={<RemindersPage />} />

        <Route path="/tracking" element={<TrackPage />} />
        <Route path="/notifications" element={<NotificationsPage />} />
        <Route path="/updates" element={<ResourcesPage />} />
        <Route path="/settings" element={<ComingSoonPage title="Settings" />} />
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

export default function App() {
  return <AppRoutes />;
}
