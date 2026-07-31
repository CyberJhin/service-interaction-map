import { lazy, Suspense } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'

const UploadPage = lazy(() => import('./pages/UploadPage').then((module) => ({ default: module.UploadPage })))
const MapPage = lazy(() => import('./pages/MapPage').then((module) => ({ default: module.MapPage })))
const ServicesPage = lazy(() => import('./pages/ServicesPage').then((module) => ({ default: module.ServicesPage })))
const SavedMapsPage = lazy(() => import('./pages/SavedMapsPage').then((module) => ({ default: module.SavedMapsPage })))

export default function App() {
  return (
    <Suspense fallback={<div className="route-loading">Загружаем интерфейс…</div>}>
      <Routes>
        <Route path="/" element={<UploadPage />} />
        <Route path="/catalogs/:catalogId/map" element={<MapPage />} />
        <Route path="/catalogs/:catalogId/services" element={<ServicesPage />} />
        <Route path="/catalogs/:catalogId/saved-maps" element={<SavedMapsPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Suspense>
  )
}
