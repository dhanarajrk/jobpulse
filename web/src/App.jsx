import { Navigate, Route, Routes } from 'react-router-dom'
import ProtectedLayout from './components/ProtectedLayout'
import UploadPage from './pages/UploadPage'
import ProfilePage from './pages/ProfilePage'
import ResultsPage from './pages/ResultsPage'
import LoginPage from './pages/LoginPage'
import AccountPage from './pages/AccountPage'
import SavedSearchesPage from './pages/SavedSearchesPage'
import PrivacyPage from './pages/PrivacyPage'
import AnalyticsDashboard from './pages/AnalyticsDashboard'

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/privacy" element={<PrivacyPage />} />
      <Route path="/dashboard" element={<AnalyticsDashboard />} />
      <Route element={<ProtectedLayout />}>
        <Route path="/" element={<Navigate to="/upload" replace />} />
        <Route path="/upload" element={<UploadPage />} />
        <Route path="/profiles/:id" element={<ProfilePage />} />
        <Route path="/results/:searchId" element={<ResultsPage />} />
        <Route path="/account" element={<AccountPage />} />
        <Route path="/saved-searches" element={<SavedSearchesPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/upload" replace />} />
    </Routes>
  )
}
