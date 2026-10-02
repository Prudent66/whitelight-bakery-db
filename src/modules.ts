export type ModuleDef = {
  path: string;
  title: string;
  permission: string;
  phase: string;
  icon: string;
  section: 'overview' | 'operations' | 'business' | 'admin';
  implemented: boolean;
};

export const MODULES: ModuleDef[] = [
  { path: '/dashboard', title: 'Dashboard', permission: 'dashboard.view', phase: '1', icon: 'grid', section: 'overview', implemented: true },
  { path: '/factories', title: 'Factories', permission: 'factories.view', phase: '1', icon: 'factory', section: 'overview', implemented: true },
  { path: '/database', title: 'Database Overview', permission: 'database_overview.view', phase: '1', icon: 'database', section: 'overview', implemented: true },

  { path: '/employees', title: 'Employees', permission: 'employees.view', phase: '2', icon: 'users', section: 'operations', implemented: true },
  { path: '/attendance', title: 'Attendance', permission: 'attendance.view', phase: '2', icon: 'clipboard', section: 'operations', implemented: true },
  { path: '/performance', title: 'Performance', permission: 'employee_performance.view', phase: '2', icon: 'award', section: 'operations', implemented: true },
  { path: '/products', title: 'Products', permission: 'products.view', phase: '3', icon: 'box', section: 'operations', implemented: true },
  { path: '/raw-materials', title: 'Raw Materials', permission: 'raw_materials.view', phase: '3', icon: 'layers', section: 'operations', implemented: true },
  { path: '/recipes', title: 'Recipes', permission: 'recipes.view', phase: '6', icon: 'flask', section: 'operations', implemented: true },
  { path: '/production', title: 'Production Batches', permission: 'production.view', phase: '6', icon: 'trending', section: 'operations', implemented: true },
  { path: '/production-plans', title: 'Production Plans', permission: 'production.view', phase: '6', icon: 'trending', section: 'operations', implemented: true },
  { path: '/production-waste', title: 'Production Waste', permission: 'production.view', phase: '6', icon: 'alert', section: 'operations', implemented: true },
  { path: '/production-reports', title: 'Production Reports', permission: 'production.view', phase: '6', icon: 'file', section: 'operations', implemented: true },
  { path: '/warehouses', title: 'Warehouses', permission: 'warehouses.view', phase: '3', icon: 'database', section: 'operations', implemented: true },
  { path: '/inventory', title: 'Inventory', permission: 'inventory.view', phase: '3', icon: 'box', section: 'operations', implemented: true },
  { path: '/purchase-orders', title: 'Purchase Orders', permission: 'purchases.view', phase: '4', icon: 'cart', section: 'operations', implemented: true },
  { path: '/purchase-receiving', title: 'Goods Receipts', permission: 'purchases.view', phase: '4', icon: 'cart', section: 'operations', implemented: true },
  { path: '/purchase-returns', title: 'Purchase Returns', permission: 'purchases.view', phase: '4', icon: 'cart', section: 'operations', implemented: true },
  { path: '/suppliers', title: 'Suppliers', permission: 'suppliers.view', phase: '4', icon: 'truck', section: 'operations', implemented: true },
  { path: '/supplier-invoices', title: 'Supplier Invoices', permission: 'purchases.view', phase: '4', icon: 'file', section: 'operations', implemented: true },
  { path: '/supplier-payments', title: 'Supplier Payments', permission: 'purchases.view', phase: '4', icon: 'dollar', section: 'operations', implemented: true },
  { path: '/customers', title: 'Customers', permission: 'customers.view', phase: '5', icon: 'users', section: 'operations', implemented: true },
  { path: '/sales', title: 'Sales', permission: 'sales.view', phase: '5', icon: 'cart', section: 'operations', implemented: true },
  { path: '/customer-payments', title: 'Customer Payments', permission: 'sales.view', phase: '5', icon: 'dollar', section: 'operations', implemented: true },
  { path: '/sales-returns', title: 'Sales Returns', permission: 'sales.view', phase: '5', icon: 'cart', section: 'operations', implemented: true },
  { path: '/expense-categories', title: 'Expense Categories', permission: 'expenses.view', phase: '7', icon: 'file', section: 'operations', implemented: true },
  { path: '/expense-payments', title: 'Expense Payments', permission: 'expenses.view', phase: '7', icon: 'dollar', section: 'operations', implemented: true },
  { path: '/financial-periods', title: 'Financial Periods', permission: 'expenses.view', phase: '7', icon: 'calendar', section: 'operations', implemented: true },
  { path: '/financial-reports', title: 'Financial Reports', permission: 'expenses.view', phase: '7', icon: 'file', section: 'operations', implemented: true },

  { path: '/expenses', title: 'Expenses', permission: 'expenses.view', phase: '7', icon: 'dollar', section: 'business', implemented: true },
  { path: '/accounting', title: 'Accounting', permission: 'accounting.view', phase: '8', icon: 'dollar', section: 'business', implemented: true },
  { path: '/chart-of-accounts', title: 'Chart of Accounts', permission: 'accounting.view', phase: '8', icon: 'file', section: 'business', implemented: true },
  { path: '/journals', title: 'Journal Entries', permission: 'accounting.view', phase: '8', icon: 'file', section: 'business', implemented: true },
  { path: '/general-ledger', title: 'General Ledger', permission: 'accounting.view', phase: '8', icon: 'file', section: 'business', implemented: true },
  { path: '/trial-balance', title: 'Trial Balance', permission: 'accounting.view', phase: '8', icon: 'file', section: 'business', implemented: true },
  { path: '/profit-loss', title: 'Profit & Loss', permission: 'accounting.view', phase: '8', icon: 'file', section: 'business', implemented: true },
  { path: '/balance-sheet', title: 'Balance Sheet', permission: 'accounting.view', phase: '8', icon: 'file', section: 'business', implemented: true },
  { path: '/accounts-receivable', title: 'Accounts Receivable', permission: 'accounting.view', phase: '8', icon: 'dollar', section: 'business', implemented: true },
  { path: '/accounts-payable', title: 'Accounts Payable', permission: 'accounting.view', phase: '8', icon: 'dollar', section: 'business', implemented: true },
  { path: '/accounting-reconciliation', title: 'Accounting Reconciliation', permission: 'accounting.view', phase: '8', icon: 'shield', section: 'business', implemented: true },
  { path: '/reports', title: 'Reports', permission: 'reports.view', phase: '9', icon: 'file', section: 'business', implemented: false },
  { path: '/monthly', title: 'Monthly Presentation', permission: 'monthly_presentation.view', phase: '9', icon: 'file', section: 'business', implemented: false },
  { path: '/distributors', title: 'Distributor Performance', permission: 'awards.view', phase: '9', icon: 'trending', section: 'business', implemented: false },
  { path: '/awards', title: 'Awards', permission: 'awards.view', phase: '9', icon: 'award', section: 'business', implemented: true },
  { path: '/deliveries', title: 'Deliveries', permission: 'deliveries.view', phase: '9', icon: 'trending', section: 'operations', implemented: true },
  { path: '/payroll', title: 'Payroll', permission: 'payroll.view', phase: '9', icon: 'dollar', section: 'business', implemented: true },
  { path: '/notifications', title: 'Notifications', permission: 'notifications.view', phase: '9', icon: 'bell', section: 'business', implemented: true },

  { path: '/users', title: 'Users & Roles', permission: 'users_roles.view', phase: '1', icon: 'shield', section: 'admin', implemented: true },
  { path: '/audit', title: 'Audit Log', permission: 'audit_log.view', phase: '1', icon: 'shield', section: 'admin', implemented: true },
  { path: '/settings', title: 'Settings', permission: 'settings.view', phase: '1', icon: 'gear', section: 'admin', implemented: true },
];

export function findModule(path: string): ModuleDef | undefined {
  return MODULES.find((m) => m.path === path);
}
