import { lazy, Suspense } from 'react'
import { createBrowserRouter, Navigate, RouterProvider } from 'react-router-dom'
import { AuthGate, AuthProvider, PublicAuthGate } from './auth/AuthContext'

const UploadPage = lazy(() => import('./pages/UploadPage').then((module) => ({ default: module.UploadPage })))
const CatalogsPage = lazy(() => import('./pages/CatalogsPage').then((module) => ({ default: module.CatalogsPage })))
const CatalogAccessPage = lazy(() => import('./pages/CatalogAccessPage').then((module) => ({ default: module.CatalogAccessPage })))
const MapPage = lazy(() => import('./pages/MapPage').then((module) => ({ default: module.MapPage })))
const ServicesPage = lazy(() => import('./pages/ServicesPage').then((module) => ({ default: module.ServicesPage })))
const SavedMapsPage = lazy(() => import('./pages/SavedMapsPage').then((module) => ({ default: module.SavedMapsPage })))
const RevisionsPage = lazy(() => import('./pages/RevisionsPage').then((module) => ({ default: module.RevisionsPage })))
const LoginPage = lazy(() => import('./pages/LoginPage').then((module) => ({ default: module.LoginPage })))
const SetupPage = lazy(() => import('./pages/SetupPage').then((module) => ({ default: module.SetupPage })))
const UsersPage = lazy(() => import('./pages/UsersPage').then((module) => ({ default: module.UsersPage })))

const router = createBrowserRouter([
  { element: <PublicAuthGate setup />, children: [{ path: '/setup', element: <SetupPage /> }] },
  { element: <PublicAuthGate />, children: [{ path: '/login', element: <LoginPage /> }] },
  { element: <AuthGate />, children: [
    { path: '/', element: <CatalogsPage /> },
    { path: '/catalogs/new', element: <UploadPage /> },
    { path: '/catalogs/:catalogId/map', element: <MapPage /> },
    { path: '/catalogs/:catalogId/services', element: <ServicesPage /> },
    { path: '/catalogs/:catalogId/saved-maps', element: <SavedMapsPage /> },
    { path: '/catalogs/:catalogId/revisions', element: <RevisionsPage /> },
    { path: '/catalogs/:catalogId/access', element: <CatalogAccessPage /> },
    { path: '/users', element: <UsersPage /> },
  ] },
  { path: '*', element: <Navigate to="/" replace /> },
])

export default function App() {
  return (
    <Suspense fallback={<div className="route-loading">Загружаем интерфейс…</div>}>
      <AuthProvider><RouterProvider router={router} /></AuthProvider>
    </Suspense>
  )
}
