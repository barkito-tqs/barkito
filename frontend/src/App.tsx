import { Compass } from 'lucide-react';
import { useEffect, type ReactNode } from 'react';
import { Link, Navigate, Route, Routes } from 'react-router-dom';
import { loadBoats, loadDocks, loadTechnicians, loadTickets } from './api/store';
import { HOME_BY_ROLE, useSession } from './auth/session';
import { AppShell } from './components/AppShell';
import { RequireRole } from './components/RequireRole';
import { Empty } from './components/ui';
import type { Role } from './domain/types';
import { SignIn } from './pages/SignIn';
import { AdminHome } from './pages/admin/AdminHome';
import { Berths } from './pages/client/Berths';
import { Kpis } from './pages/client/Kpis';
import { Rules } from './pages/client/Rules';
import { TechnicalMetrics } from './pages/client/TechnicalMetrics';
import { BoatDetail } from './pages/operator/BoatDetail';
import { DockDetail } from './pages/operator/DockDetail';
import { Docks } from './pages/operator/Docks';
import { Fleet } from './pages/operator/Fleet';
import { Technicians } from './pages/operator/Technicians';
import { Tickets } from './pages/operator/Tickets';
import { MyTickets, TicketDetail } from './pages/technician/MyTickets';
import { FindBoats } from './pages/user/FindBoats';
import { MyTrip } from './pages/user/MyTrip';
import { Trips } from './pages/user/Trips';
import { Unlock } from './pages/user/Unlock';
import { Wallet } from './pages/user/Wallet';

function Home() {
  const { status, user } = useSession();
  if (status !== 'ready') return <SignIn />;
  return <Navigate to={user ? HOME_BY_ROLE[user.role] : '/sign-in'} replace />;
}

function NotFound() {
  return (
    <div className="card">
      <Empty icon={<Compass aria-hidden="true" />} title="This Page Does Not Exist">
        <Link className="btn btn-primary" to="/">
          Go Home
        </Link>
      </Empty>
    </div>
  );
}

const AREAS: { path: string; role: Role; element: ReactNode }[] = [
  { path: 'boats', role: 'END_USER', element: <FindBoats /> },
  { path: 'unlock', role: 'END_USER', element: <Unlock /> },
  { path: 'trip', role: 'END_USER', element: <MyTrip /> },
  { path: 'trips', role: 'END_USER', element: <Trips /> },
  { path: 'wallet', role: 'END_USER', element: <Wallet /> },
  { path: 'fleet', role: 'OPERATOR', element: <Fleet /> },
  { path: 'fleet/:boatId', role: 'OPERATOR', element: <BoatDetail /> },
  { path: 'docks', role: 'OPERATOR', element: <Docks /> },
  { path: 'docks/:dockId', role: 'OPERATOR', element: <DockDetail /> },
  { path: 'tickets', role: 'OPERATOR', element: <Tickets /> },
  { path: 'technicians', role: 'OPERATOR', element: <Technicians /> },
  { path: 'my-tickets', role: 'TECHNICIAN', element: <MyTickets /> },
  { path: 'my-tickets/:ticketId', role: 'TECHNICIAN', element: <TicketDetail /> },
  { path: 'kpis', role: 'CLIENT_MANAGER', element: <Kpis /> },
  { path: 'technical-metrics', role: 'CLIENT_MANAGER', element: <TechnicalMetrics /> },
  { path: 'rules', role: 'CLIENT_MANAGER', element: <Rules /> },
  { path: 'berths', role: 'CLIENT_MANAGER', element: <Berths /> },
  { path: 'admin', role: 'ADMIN', element: <AdminHome /> },
];

export function App() {
  const { user } = useSession();
  const isOperator = user?.role === 'OPERATOR';

  // US-04, US-07, US-21, US-39: the dock, fleet, ticket and technician endpoints belong to the
  // operator; other roles keep the seed data, which the reservation and trip mocks still use. The
  // docks come first so that each boat is placed at the dock of its berth.
  useEffect(() => {
    if (!isOperator) return;
    void loadDocks().then(loadBoats);
    void loadTickets();
    void loadTechnicians();
  }, [isOperator]);

  return (
    <Routes>
      <Route path="/sign-in" element={<SignIn />} />
      <Route path="/" element={<Home />} />
      <Route element={<AppShell />}>
        {AREAS.map(({ path, role, element }) => (
          <Route
            key={path}
            path={path}
            element={<RequireRole role={role}>{element}</RequireRole>}
          />
        ))}
        <Route path="*" element={<NotFound />} />
      </Route>
    </Routes>
  );
}
