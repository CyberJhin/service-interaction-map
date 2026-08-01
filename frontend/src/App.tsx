import { lazy, Suspense } from 'react'
import { createBrowserRouter, Navigate, RouterProvider } from 'react-router-dom'

const UploadPage = lazy(() => import('./pages/UploadPage').then((module) => ({ default: module.UploadPage })))
const MapPage = lazy(() => import('./pages/MapPage').then((module) => ({ default: module.MapPage })))
const ServicesPage = lazy(() => import('./pages/ServicesPage').then((module) => ({ default: module.ServicesPage })))
const SavedMapsPage = lazy(() => import('./pages/SavedMapsPage').then((module) => ({ default: module.SavedMapsPage })))
const RevisionsPage = lazy(() => import('./pages/RevisionsPage').then((module) => ({ default: module.RevisionsPage })))

const router = createBrowserRouter([
  { path: '/', element: <UploadPage /> },
  { path: '/catalogs/:catalogId/map', element: <MapPage /> },
  { path: '/catalogs/:catalogId/services', element: <ServicesPage /> },
  { path: '/catalogs/:catalogId/saved-maps', element: <SavedMapsPage /> },
  { path: '/catalogs/:catalogId/revisions', element: <RevisionsPage /> },
  { path: '*', element: <Navigate to="/" replace /> },
])

export default function App() {
  return (
    <Suspense fallback={<div className="route-loading">Загружаем интерфейс…</div>}>
      <RouterProvider router={router} />
    </Suspense>
  )
}
