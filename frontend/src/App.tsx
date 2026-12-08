import { Navigate, Route, Routes } from 'react-router-dom';
import { useAuth } from './auth/AuthContext';
import { RequireAuth } from './auth/RequireAuth';
import { Layout } from './components/Layout';
import { LoginPage } from './pages/LoginPage';
import { RegisterPage } from './pages/RegisterPage';
import { WelcomePage } from './pages/WelcomePage';
import { PropertiesPage } from './properties/PropertiesPage';
import { PropertyDetailPage } from './properties/PropertyDetailPage';
import { MyLeasesPage } from './tenant/MyLeasesPage';
import { InvoicesPage } from './leases/InvoicesPage';
import { LeaseDetailPage } from './leases/LeaseDetailPage';
import { LeasesPage } from './leases/LeasesPage';
import { NewLeasePage } from './leases/NewLeasePage';
import { MaintenanceDetailPage } from './maintenance/MaintenanceDetailPage';
import { MaintenanceListPage } from './maintenance/MaintenanceListPage';
import { NewMaintenancePage } from './maintenance/NewMaintenancePage';
import { PaymentResultPage } from './payments/PaymentResultPage';

/** "/home" sends each role to its own home page. */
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
        <Route path="/" element={<WelcomePage />} />
        <Route path="/home" element={<RequireAuth><Home /></RequireAuth>} />
        <Route path="/properties" element={<RequireAuth role="MANAGER"><PropertiesPage /></RequireAuth>} />
        <Route path="/properties/:propertyId"
               element={<RequireAuth role="MANAGER"><PropertyDetailPage /></RequireAuth>} />
        <Route path="/leases" element={<RequireAuth role="MANAGER"><LeasesPage /></RequireAuth>} />
        <Route path="/leases/new" element={<RequireAuth role="MANAGER"><NewLeasePage /></RequireAuth>} />
        <Route path="/my-leases" element={<RequireAuth role="TENANT"><MyLeasesPage /></RequireAuth>} />
        {/* Both roles: the API decides which leases, invoices and requests each may see. */}
        <Route path="/leases/:leaseId" element={<RequireAuth><LeaseDetailPage /></RequireAuth>} />
        <Route path="/payments" element={<RequireAuth><InvoicesPage /></RequireAuth>} />
        <Route path="/payments/result" element={<RequireAuth role="TENANT"><PaymentResultPage /></RequireAuth>} />
        <Route path="/maintenance" element={<RequireAuth><MaintenanceListPage /></RequireAuth>} />
        <Route path="/maintenance/new" element={<RequireAuth role="TENANT"><NewMaintenancePage /></RequireAuth>} />
        <Route path="/maintenance/:requestId" element={<RequireAuth><MaintenanceDetailPage /></RequireAuth>} />
        <Route path="*" element={<p className="muted center">Page not found.</p>} />
      </Route>
    </Routes>
  );
}
