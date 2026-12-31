import { useLayoutEffect } from 'react'
import { Navigate, Route, Routes, useLocation } from 'react-router-dom'
import About from './pages/landing/About.jsx'
import Navbar from './components/Navbar.jsx'
import BrowsePage from './pages/BrowsePage.jsx'
import LoginPage from './pages/LoginPage.jsx'
import RegisterPage from './pages/RegisterPage.jsx'
import SavedPage from './pages/SavedPage.jsx'
import MySubmissionsPage from './pages/MySubmissionsPage.jsx'
import SubmitPage from './pages/SubmitPage.jsx'
import ReviewQueuePage from './pages/ReviewQueuePage.jsx'
import LandingPage from './pages/landing/LandingPage.jsx'
import { useAuth } from './auth/AuthContext.jsx'

function RequireAuth({ children, admin = false }) {
  const { isLoggedIn, isAdmin } = useAuth()
  const location = useLocation()
  if (!isLoggedIn) {
    return <Navigate to="/login" state={{ from: location.pathname }} replace />
  }
  if (admin && !isAdmin) {
    return <Navigate to="/browse" replace />
  }
  return children
}

function AppShell() {
  const { pathname } = useLocation()
  useLayoutEffect(() => {
    window.scrollTo(0, 0)
  }, [pathname])

  return (
    <div className="flex min-h-screen flex-col">
      <Navbar />
      <main className="mx-auto w-full max-w-6xl flex-1 px-5 pb-24 pt-20">
        <Routes>
          <Route path="/about" element={<About />} />
          <Route path="/browse" element={<BrowsePage />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route
            path="/saved"
            element={
              <RequireAuth>
                <SavedPage />
              </RequireAuth>
            }
          />
          <Route
            path="/my-submissions"
            element={
              <RequireAuth>
                <MySubmissionsPage />
              </RequireAuth>
            }
          />
          <Route
            path="/submit"
            element={
              <RequireAuth>
                <SubmitPage />
              </RequireAuth>
            }
          />
          <Route
            path="/review"
            element={
              <RequireAuth admin>
                <ReviewQueuePage />
              </RequireAuth>
            }
          />
          <Route path="*" element={<Navigate to="/browse" replace />} />
        </Routes>
      </main>
    </div>
  )
}

export default function App() {
  return (
    <Routes>
      <Route
        path="/"
        element={
          <>
            <Navbar />
            <main>
              <LandingPage />
            </main>
          </>
        }
      />
      <Route path="*" element={<AppShell />} />
    </Routes>
  )
}
