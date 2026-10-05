import { AppProvider, useApp } from './context/AppContext';
import { LoginScreen } from './components/LoginScreen';
import { Shell } from './components/Shell';
import { DashboardScreen } from './screens/DashboardScreen';
import { FactoriesScreen } from './screens/FactoriesScreen';
import { FactoryDetailScreen } from './screens/FactoryDetailScreen';
import { DatabaseOverviewScreen } from './screens/DatabaseOverviewScreen';
import { WarehousesScreen } from './screens/WarehousesScreen';
import { EmployeesScreen } from './screens/EmployeesScreen';
import { EmployeeDetailScreen } from './screens/EmployeeDetailScreen';
import { AttendanceScreen } from './screens/AttendanceScreen';
import { PerformanceScreen } from './screens/PerformanceScreen';
import { ItemsScreen } from './screens/ItemsScreen';
import { InventoryScreen } from './screens/InventoryScreen';
import { InventoryDetailScreen } from './screens/InventoryDetailScreen';
import { SuppliersScreen, SupplierDetailScreen } from './screens/SuppliersScreen';
import { PurchaseOrdersScreen, PurchaseOrderDetailScreen } from './screens/PurchaseOrdersScreen';
import {
  ReceiptsScreen,
  ReceiptDetailScreen,
  InvoicesScreen,
  PaymentsScreen,
  ReturnsScreen,
} from './screens/PayablesScreens';
import {
  CustomersScreen,
  CustomerDetailScreen,
  SalesScreen,
  SaleDetailScreen,
  CustomerPaymentsScreen,
  SalesReturnsScreen,
} from './screens/SalesScreens';
import {
  RecipesScreen,
  RecipeDetailScreen,
  ProductionPlansScreen,
  ProductionBatchesScreen,
  ProductionBatchDetailScreen,
  ProductionWasteScreen,
  ProductionReportsScreen,
} from './screens/ProductionScreens';
import {
  ExpensesScreen,
  ExpenseDetailScreen,
  ExpenseCategoriesScreen,
  ExpensePaymentsScreen,
  FinancialPeriodsScreen,
  FinancialReportsScreen,
} from './screens/FinanceScreens';
import {
  DeliveriesScreen,
  PayrollScreen,
  DistributorAwardsScreen,
  NotificationsScreen,
} from './screens/OperationsScreens';
import {
  ReportsScreen,
  MonthlyPresentationScreen,
  DistributorPerformanceScreen,
} from './screens/ReportsScreens';
import {
  AccountingDashboardScreen,
  ChartOfAccountsScreen,
  JournalsScreen,
  GeneralLedgerScreen,
  TrialBalanceScreen,
  ProfitLossScreen,
  BalanceSheetScreen,
  AccountsReceivableScreen,
  AccountsPayableScreen,
  ReconciliationScreen,
} from './screens/AccountingScreens';
import { UsersRolesScreen } from './screens/UsersRolesScreen';
import { AuditLogScreen } from './screens/AuditLogScreen';
import { SettingsScreen } from './screens/SettingsScreen';
import { PlaceholderScreen } from './screens/PlaceholderScreen';
import { findModule } from './modules';
import { Icon } from './components/Icon';

function Toasts() {
  const { toasts, dismissToast } = useApp();
  if (!toasts.length) return null;
  return (
    <div className="toast-stack">
      {toasts.map((t) => (
        <button key={t.id} className={`toast toast-${t.kind}`} onClick={() => dismissToast(t.id)}>
          <Icon name={t.kind === 'error' ? 'alert' : 'check'} size={16} />
          {t.text}
        </button>
      ))}
    </div>
  );
}

function PendingAccountScreen() {
  const { profile, session } = useApp();
  return (
    <div className="login-screen">
      <div className="login-hero">
        <div className="login-logo">WB</div>
        <h1>WHITELIGHT BAKERY</h1>
        <p>Account Pending Activation</p>
      </div>
      <div className="login-card">
        <h2>Hello, {profile?.full_name || session?.user.email}</h2>
        <p className="login-sub">
          Your account has been created but does not yet have an active role. For security,
          database access is blocked until the Owner or an IT administrator assigns your
          role and factory access.
        </p>
        <p className="login-sub">
          If you believe this is an error, contact your administrator.
        </p>
      </div>
    </div>
  );
}

function Router() {
  const { route } = useApp();
  const { path, param } = route;

  switch (path) {
    case '/dashboard':
      return <DashboardScreen />;
    case '/factories':
      return param ? <FactoryDetailScreen factoryId={param} /> : <FactoriesScreen />;
    case '/database':
      return <DatabaseOverviewScreen />;
    case '/warehouses':
      return <WarehousesScreen />;
    case '/employees':
      return param ? <EmployeeDetailScreen employeeId={param} /> : <EmployeesScreen />;
    case '/attendance':
      return <AttendanceScreen />;
    case '/performance':
      return <PerformanceScreen />;
    case '/products':
      return <ItemsScreen />;
    case '/raw-materials':
      return <ItemsScreen defaultType="raw_material" />;
    case '/inventory':
      return param ? <InventoryDetailScreen itemId={param} /> : <InventoryScreen />;
    case '/suppliers':
      return param ? <SupplierDetailScreen supplierId={param} /> : <SuppliersScreen />;
    case '/purchase-orders':
      return param ? <PurchaseOrderDetailScreen poId={param} /> : <PurchaseOrdersScreen />;
    case '/purchase-receiving':
      return param ? <ReceiptDetailScreen receiptId={param} /> : <ReceiptsScreen />;
    case '/supplier-invoices':
      return <InvoicesScreen />;
    case '/supplier-payments':
      return <PaymentsScreen />;
    case '/purchase-returns':
      return <ReturnsScreen />;
    case '/customers':
      return param ? <CustomerDetailScreen customerId={param} /> : <CustomersScreen />;
    case '/sales':
      return param ? <SaleDetailScreen saleId={param} /> : <SalesScreen />;
    case '/customer-payments':
      return <CustomerPaymentsScreen />;
    case '/sales-returns':
      return <SalesReturnsScreen />;
    case '/recipes':
      return param ? <RecipeDetailScreen recipeId={param} /> : <RecipesScreen />;
    case '/production':
      return param ? <ProductionBatchDetailScreen batchId={param} /> : <ProductionBatchesScreen />;
    case '/production-plans':
      return <ProductionPlansScreen />;
    case '/production-waste':
      return <ProductionWasteScreen />;
    case '/production-reports':
      return <ProductionReportsScreen />;
    case '/expenses':
      return param ? <ExpenseDetailScreen expenseId={param} /> : <ExpensesScreen />;
    case '/expense-categories':
      return <ExpenseCategoriesScreen />;
    case '/expense-payments':
      return <ExpensePaymentsScreen />;
    case '/financial-periods':
      return <FinancialPeriodsScreen />;
    case '/financial-reports':
      return <FinancialReportsScreen />;
    case '/accounting':
      return <AccountingDashboardScreen />;
    case '/chart-of-accounts':
      return <ChartOfAccountsScreen />;
    case '/journals':
      return <JournalsScreen />;
    case '/general-ledger':
      return <GeneralLedgerScreen />;
    case '/trial-balance':
      return <TrialBalanceScreen />;
    case '/profit-loss':
      return <ProfitLossScreen />;
    case '/balance-sheet':
      return <BalanceSheetScreen />;
    case '/accounts-receivable':
      return <AccountsReceivableScreen />;
    case '/accounts-payable':
      return <AccountsPayableScreen />;
    case '/accounting-reconciliation':
      return <ReconciliationScreen />;
    case '/deliveries':
      return <DeliveriesScreen />;
    case '/payroll':
      return <PayrollScreen />;
    case '/awards':
      return <DistributorAwardsScreen />;
    case '/notifications':
      return <NotificationsScreen />;
    case '/reports':
      return <ReportsScreen />;
    case '/monthly':
      return <MonthlyPresentationScreen />;
    case '/distributors':
      return <DistributorPerformanceScreen />;
    case '/users':
      return <UsersRolesScreen />;
    case '/audit':
      return <AuditLogScreen />;
    case '/settings':
      return <SettingsScreen />;
    default: {
      const mod = findModule(path);
      if (mod) return <PlaceholderScreen path={path} />;
      return (
        <div className="screen">
          <div className="placeholder-card">
            <div className="placeholder-icon">
              <Icon name="alert" size={30} />
            </div>
            <h2>Screen not found</h2>
            <p>The requested screen does not exist.</p>
          </div>
        </div>
      );
    }
  }
}

function Gate() {
  const { session, profile, initializing } = useApp();

  if (initializing) {
    return (
      <div className="splash">
        <div className="login-logo">WB</div>
        <p>Loading Whitelight Bakery Database...</p>
      </div>
    );
  }

  if (!session) return <LoginScreen />;
  // No active role → database access is blocked server-side; show pending state.
  if (!profile || profile.status !== 'active' || !profile.role_id) return <PendingAccountScreen />;

  return (
    <Shell>
      <Router />
    </Shell>
  );
}

export default function App() {
  return (
    <AppProvider>
      <Gate />
      <Toasts />
    </AppProvider>
  );
}
