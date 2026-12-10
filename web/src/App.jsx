import { Navigate, Route, Routes } from 'react-router-dom'
import UploadPage from './pages/UploadPage'
import ProfilePage from './pages/ProfilePage'
import ResultsPage from './pages/ResultsPage'

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/upload" replace />} />
      <Route path="/upload" element={<UploadPage />} />
      <Route path="/profiles/:id" element={<ProfilePage />} />
      <Route path="/results/:searchId" element={<ResultsPage />} />
      <Route path="*" element={<Navigate to="/upload" replace />} />
    </Routes>
  )
}
