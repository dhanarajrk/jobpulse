import { Navigate, Route, Routes } from 'react-router-dom'
import ProtectedLayout from './components/ProtectedLayout'
import UploadPage from './pages/UploadPage'
import ProfilePage from './pages/ProfilePage'
import ResultsPage from './pages/ResultsPage'
import LoginPage from './pages/LoginPage'
import AccountPage from './pages/AccountPage'
import SavedSearchesPage from './pages/SavedSearchesPage'
import ApplicationsPage from './pages/ApplicationsPage'
import PrivacyPage from './pages/PrivacyPage'

export default function App() {
  return (
    <div className="app-shell">
      <div className="ambient-blobs" aria-hidden="true">
        <span className="ambient-blob ambient-violet" aria-hidden="true" />
        <span className="ambient-blob ambient-sky" aria-hidden="true" />
        <span className="ambient-blob ambient-pink" aria-hidden="true" />
        <span className="ambient-blob ambient-mint" aria-hidden="true" />
      </div>
      <div className="app-content">
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/privacy" element={<PrivacyPage />} />
          <Route element={<ProtectedLayout />}>
            <Route path="/" element={<Navigate to="/upload" replace />} />
            <Route path="/upload" element={<UploadPage />} />
            <Route path="/profiles/:id" element={<ProfilePage />} />
            <Route path="/results/:searchId" element={<ResultsPage />} />
            <Route path="/account" element={<AccountPage />} />
            <Route path="/saved-searches" element={<SavedSearchesPage />} />
            <Route path="/applications" element={<ApplicationsPage />} />
          </Route>
          <Route path="*" element={<Navigate to="/upload" replace />} />
        </Routes>
      </div>
    </div>
  )
}
