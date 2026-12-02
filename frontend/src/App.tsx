import { Navigate, Route, Routes } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import { RequireAuth } from './auth/RequireAuth';
import { Layout } from './components/Layout';
import { LoginPage } from './pages/LoginPage';
import { RegisterPage } from './pages/RegisterPage';
import { PropertiesPage } from './properties/PropertiesPage';
import { PropertyDetailPage } from './properties/PropertyDetailPage';
import { MyLeasesPage } from './tenant/MyLeasesPage';

/** "/" sends each role to its own home page. */
function Home() {
  const { user } = useAuth();
  return <Navigate to={user?.role === 'TENANT' ? '/my-leases' : '/properties'} replace />;
}

export function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/" element={<RequireAuth><Home /></RequireAuth>} />
        <Route path="/properties" element={<RequireAuth role="MANAGER"><PropertiesPage /></RequireAuth>} />
        <Route path="/properties/:propertyId"
               element={<RequireAuth role="MANAGER"><PropertyDetailPage /></RequireAuth>} />
        <Route path="/my-leases" element={<RequireAuth role="TENANT"><MyLeasesPage /></RequireAuth>} />
        <Route path="*" element={<p className="muted center">Page not found.</p>} />
      </Route>
    </Routes>
  );
}
