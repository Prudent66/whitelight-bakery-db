import { supabase } from './supabase';
import type {
  AttendanceRecord,
  AttendanceRecordRow,
  AuditLog,
  Department,
  Employee,
  EmployeeRow,
  ExpiryAlert,
  Factory,
  FactoryRow,
  InventoryBalanceRow,
  InventoryMovementRow,
  InventorySummary,
  Item,
  ItemRow,
  PerformanceRecordRow,
  ProductCategory,
  Profile,
  ProfileRow,
  Role,
  Scope,
  StockAlert,
  UnitOfMeasure,
  Warehouse,
  WarehouseLocation,
} from '../types';

export class AppError extends Error {
  friendly: string;
  cause?: unknown;
  constructor(friendly: string, cause?: unknown) {
    super(friendly);
    this.friendly = friendly;
    this.cause = cause;
  }
}

export function toAppError(err: unknown, fallback: string): AppError {
  let message = '';
  if (err instanceof Error) message = err.message;
  else if (typeof err === 'object' && err !== null) message = JSON.stringify(err);
  else message = String(err);
  // Translate the common Postgres/RLS failures into friendly copy.
  if (/row-level security|permission denied/i.test(message)) {
    return new AppError('You are not authorized to perform this action.', err);
  }
  return new AppError(message || fallback, err);
}

// ---------- Factories & warehouses ----------

export async function fetchFactories(): Promise<FactoryRow[]> {
  const { data, error } = await supabase
    .from('factories')
    .select('*, warehouses(id)')
    .order('code');
  if (error) throw toAppError(error, 'Could not load factories.');
  return (data ?? []) as FactoryRow[];
}

export async function fetchWarehouses(factoryId?: string): Promise<Warehouse[]> {
  let q = supabase.from('warehouses').select('*').order('code');
  if (factoryId) q = q.eq('factory_id', factoryId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load warehouses.');
  return (data ?? []) as Warehouse[];
}

export async function fetchWarehouseLocations(
  warehouseId: string,
): Promise<WarehouseLocation[]> {
  const { data, error } = await supabase
    .from('warehouse_locations')
    .select('*')
    .eq('warehouse_id', warehouseId)
    .order('name');
  if (error) throw toAppError(error, 'Could not load warehouse locations.');
  return (data ?? []) as WarehouseLocation[];
}

export async function fetchFactory(id: string): Promise<Factory | null> {
  const { data, error } = await supabase
    .from('factories')
    .select('*')
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the factory.');
  return (data ?? null) as Factory | null;
}

// ---------- Dashboard ----------

export type DashboardData = {
  factories: FactoryRow[];
  totalWarehouses: number;
  totalUsers: number;
  recentActivity: AuditLog[];
};

export async function fetchDashboard(
  scope: Scope,
  accessibleFactoryIds: string[],
): Promise<DashboardData> {
  let q = supabase.from('factories').select('*, warehouses(id)').order('code');
  if (scope.type === 'factory') q = q.eq('id', scope.factoryId);
  else if (scope.type === 'multi')
    q = q.in('id', scope.factoryIds.length ? scope.factoryIds : ['00000000-0000-0000-0000-000000000000']);
  const { data: factories, error } = await q;
  if (error) throw toAppError(error, 'Could not load dashboard data.');

  const rows = (factories ?? []) as FactoryRow[];
  const totalWarehouses = rows.reduce((n, f) => n + (f.warehouses?.length ?? 0), 0);

  let totalUsers = 0;
  {
    let uq = supabase.from('profiles').select('id', { count: 'exact', head: true });
    const inScope =
      scope.type === 'factory'
        ? [scope.factoryId]
        : scope.type === 'multi'
          ? scope.factoryIds
          : accessibleFactoryIds;
    if (inScope.length) uq = uq.in('factory_id', inScope);
    const { count, error } = await uq;
    if (!error) totalUsers = count ?? 0;
  }

  let recentActivity: AuditLog[] = [];
  {
    const { data, error } = await supabase
      .from('audit_logs')
      .select('*')
      .order('created_at', { ascending: false })
      .limit(6);
    if (!error) recentActivity = (data ?? []) as AuditLog[];
  }

  return { factories: rows, totalWarehouses, totalUsers, recentActivity };
}

// ---------- Profiles / roles / permissions ----------

export async function fetchOwnProfile(): Promise<ProfileRow | null> {
  const { data, error } = await supabase
    .from('profiles')
    .select(
      `*,
       roles:role_id ( id, code, name ),
       home_factory:factory_id ( id, code, name ),
       factory_access:user_factory_access!user_id ( factory_id )`,
    )
    .eq('id', (await supabase.auth.getUser()).data.user?.id ?? '')
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load your profile.');
  return (data ?? null) as ProfileRow | null;
}

export async function fetchPermissionCodes(roleId: string): Promise<string[]> {
  const { data, error } = await supabase
    .from('role_permissions')
    .select('permissions ( code )')
    .eq('role_id', roleId);
  if (error) throw toAppError(error, 'Could not load permissions.');
  const rows = (data ?? []) as Array<{
    permissions: { code?: string } | { code?: string }[] | null;
  }>;
  const codes: string[] = [];
  for (const row of rows) {
    const p = row.permissions;
    if (!p) continue;
    if (Array.isArray(p)) {
      for (const item of p) if (item?.code) codes.push(item.code);
    } else if (p.code) {
      codes.push(p.code);
    }
  }
  return codes;
}

export async function fetchAllProfiles(): Promise<ProfileRow[]> {
  const { data, error } = await supabase
    .from('profiles')
    .select(
      `*,
       roles:role_id ( id, code, name ),
       home_factory:factory_id ( id, code, name ),
       factory_access:user_factory_access!user_id ( factory_id )`,
    )
    .order('email');
  if (error) throw toAppError(error, 'Could not load user accounts.');
  return (data ?? []) as ProfileRow[];
}

export async function fetchRoles(): Promise<Role[]> {
  const { data, error } = await supabase.from('roles').select('*').order('name');
  if (error) throw toAppError(error, 'Could not load roles.');
  return (data ?? []) as Role[];
}

export async function updateProfile(
  id: string,
  changes: Partial<Pick<Profile, 'full_name' | 'phone' | 'role_id' | 'factory_id' | 'status'>>,
): Promise<void> {
  const { error } = await supabase.from('profiles').update(changes).eq('id', id);
  if (error) throw toAppError(error, 'Could not update the account.');
}

export async function setFactoryAccess(
  userId: string,
  factoryIds: string[],
): Promise<void> {
  const { error: delErr } = await supabase
    .from('user_factory_access')
    .delete()
    .eq('user_id', userId);
  if (delErr) throw toAppError(delErr, 'Could not update factory access.');
  if (!factoryIds.length) return;
  const { error: insErr } = await supabase
    .from('user_factory_access')
    .insert(factoryIds.map((factory_id) => ({ user_id: userId, factory_id })));
  if (insErr) throw toAppError(insErr, 'Could not update factory access.');
}

// ---------- Audit ----------

export async function logAudit(entry: {
  action: string;
  module: string;
  record_id?: string | null;
  new_value?: unknown;
  previous_value?: unknown;
}): Promise<void> {
  const { data } = await supabase.auth.getUser();
  await supabase.from('audit_logs').insert({
    user_id: data.user?.id ?? null,
    user_email: data.user?.email ?? null,
    action: entry.action,
    module: entry.module,
    record_id: entry.record_id ?? null,
    new_value: entry.new_value ?? null,
    previous_value: entry.previous_value ?? null,
  });
}

export async function fetchAuditLogs(
  page: number,
  pageSize = 25,
): Promise<AuditLog[]> {
  const from = page * pageSize;
  const { data, error } = await supabase
    .from('audit_logs')
    .select('*')
    .order('created_at', { ascending: false })
    .range(from, from + pageSize - 1);
  if (error) throw toAppError(error, 'Could not load the audit log.');
  return (data ?? []) as AuditLog[];
}

// ============================================================
// PHASE 2 — Employees, Departments, Attendance, Performance
// ============================================================

export type EmployeeFilters = {
  factoryIds: string[];
  departmentId?: string;
  status?: string;
  position?: string;
  search?: string;
  page?: number;
  pageSize?: number;
};

export async function fetchEmployees(
  filters: EmployeeFilters,
): Promise<{ rows: EmployeeRow[]; hasMore: boolean }> {
  const pageSize = filters.pageSize ?? 25;
  const page = filters.page ?? 0;
  let q = supabase
    .from('employees')
    .select(
      `*,
       departments ( id, name ),
       supervisor:supervisor_id ( id, first_name, last_name ),
       factories ( id, code, name )`,
    )
    .order('employee_number')
    .range(page * pageSize, page * pageSize + pageSize);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.departmentId) q = q.eq('department_id', filters.departmentId);
  if (filters.status) q = q.eq('employment_status', filters.status);
  if (filters.position) q = q.eq('position', filters.position);
  const s = filters.search?.trim();
  if (s) {
    const pat = `%${s.replace(/[%,()]/g, '')}%`;
    q = q.or(
      `first_name.ilike.${pat},last_name.ilike.${pat},employee_number.ilike.${pat},phone.ilike.${pat},email.ilike.${pat}`,
    );
  }
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load employees.');
  const rows = (data ?? []) as EmployeeRow[];
  return { rows, hasMore: rows.length > pageSize };
}

export async function fetchEmployee(id: string): Promise<EmployeeRow | null> {
  const { data, error } = await supabase
    .from('employees')
    .select(
      `*,
       departments ( id, name ),
       supervisor:supervisor_id ( id, first_name, last_name ),
       factories ( id, code, name )`,
    )
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the employee.');
  return (data ?? null) as EmployeeRow | null;
}

export async function createEmployee(
  payload: Omit<Employee, 'id' | 'employee_number' | 'created_at' | 'updated_at'>,
): Promise<Employee> {
  const { data, error } = await supabase
    .from('employees')
    .insert(payload)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not create the employee.');
  return data as Employee;
}

export async function updateEmployee(
  id: string,
  changes: Partial<Omit<Employee, 'id' | 'employee_number' | 'created_at'>>,
): Promise<Employee> {
  const { data, error } = await supabase
    .from('employees')
    .update(changes)
    .eq('id', id)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not update the employee.');
  return data as Employee;
}

// ---------- Departments ----------

export async function fetchDepartments(): Promise<Department[]> {
  const { data, error } = await supabase
    .from('departments')
    .select('*')
    .order('name');
  if (error) throw toAppError(error, 'Could not load departments.');
  return (data ?? []) as Department[];
}

export async function createDepartment(
  name: string,
  description: string | null,
): Promise<Department> {
  const { data, error } = await supabase
    .from('departments')
    .insert({ name, description })
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not create the department.');
  return data as Department;
}

// ---------- Attendance ----------

export async function fetchAttendanceByDate(
  workDate: string,
  factoryIds: string[],
): Promise<AttendanceRecordRow[]> {
  let q = supabase
    .from('attendance')
    .select(
      '*, employees ( id, employee_number, first_name, last_name, position, factory_id )',
    )
    .eq('work_date', workDate)
    .order('updated_at', { ascending: false });
  if (factoryIds.length) q = q.in('factory_id', factoryIds);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load attendance.');
  return (data ?? []) as AttendanceRecordRow[];
}

export async function upsertAttendance(payload: {
  employee_id: string;
  work_date: string;
  status: string;
  check_in: string | null;
  check_out: string | null;
  notes: string | null;
  is_correction: boolean;
}): Promise<void> {
  const { error } = await supabase
    .from('attendance')
    .upsert(payload, { onConflict: 'employee_id,work_date' });
  if (error) throw toAppError(error, 'Could not save the attendance record.');
}

export async function fetchEmployeeAttendance(
  employeeId: string,
  sinceDate: string,
): Promise<AttendanceRecord[]> {
  const { data, error } = await supabase
    .from('attendance')
    .select('*')
    .eq('employee_id', employeeId)
    .gte('work_date', sinceDate)
    .order('work_date', { ascending: false })
    .limit(60);
  if (error) throw toAppError(error, 'Could not load attendance history.');
  return (data ?? []) as AttendanceRecord[];
}

export async function fetchWorkforceSummary(
  factoryIds: string[],
): Promise<{
  totalEmployees: number;
  activeEmployees: number;
  attendanceToday: Record<string, number>;
}> {
  const today = new Date().toISOString().slice(0, 10);
  let eq = supabase.from('employees').select('id', { count: 'exact', head: true });
  if (factoryIds.length) eq = eq.in('factory_id', factoryIds);
  const { count: totalEmployees, error: e1 } = await eq;
  if (e1) throw toAppError(e1, 'Could not count employees.');

  let aq = supabase
    .from('employees')
    .select('id', { count: 'exact', head: true })
    .eq('employment_status', 'active');
  if (factoryIds.length) aq = aq.in('factory_id', factoryIds);
  const { count: activeEmployees, error: e2 } = await aq;
  if (e2) throw toAppError(e2, 'Could not count active employees.');

  let tq = supabase.from('attendance').select('status').eq('work_date', today);
  if (factoryIds.length) tq = tq.in('factory_id', factoryIds);
  const { data, error: e3 } = await tq;
  if (e3) throw toAppError(e3, 'Could not load attendance for today.');
  const attendanceToday: Record<string, number> = {};
  for (const row of (data ?? []) as { status: string }[]) {
    attendanceToday[row.status] = (attendanceToday[row.status] ?? 0) + 1;
  }
  return {
    totalEmployees: totalEmployees ?? 0,
    activeEmployees: activeEmployees ?? 0,
    attendanceToday,
  };
}

// ---------- Performance ----------

export async function fetchPerformance(
  employeeId?: string,
): Promise<PerformanceRecordRow[]> {
  let q = supabase
    .from('employee_performance')
    .select(
      '*, employees ( id, employee_number, first_name, last_name, position ), reviewer:reviewer_id ( id, full_name )',
    )
    .order('created_at', { ascending: false })
    .limit(100);
  if (employeeId) q = q.eq('employee_id', employeeId);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load performance records.');
  return (data ?? []) as PerformanceRecordRow[];
}

export async function createPerformance(payload: {
  employee_id: string;
  review_period: string;
  performance_status: string;
  goals: string | null;
  comments: string | null;
  notes: string | null;
}): Promise<void> {
  const { error } = await supabase.from('employee_performance').insert(payload);
  if (error) throw toAppError(error, 'Could not save the performance review.');
}

// ============================================================
// PHASE 3 — Inventory: items, balances, ledger, lots, alerts
// ============================================================

export async function fetchUnits(): Promise<UnitOfMeasure[]> {
  const { data, error } = await supabase
    .from('units_of_measure')
    .select('*')
    .eq('status', 'active')
    .order('code');
  if (error) throw toAppError(error, 'Could not load units of measure.');
  return (data ?? []) as UnitOfMeasure[];
}

export async function fetchCategories(): Promise<ProductCategory[]> {
  const { data, error } = await supabase
    .from('product_categories')
    .select('*')
    .eq('status', 'active')
    .order('name');
  if (error) throw toAppError(error, 'Could not load categories.');
  return (data ?? []) as ProductCategory[];
}

export async function fetchItems(filters: {
  search?: string;
  itemType?: string;
  status?: string;
  page?: number;
}): Promise<{ rows: ItemRow[]; hasMore: boolean }> {
  const pageSize = 25;
  const page = filters.page ?? 0;
  let q = supabase
    .from('items')
    .select(
      '*, product_categories ( id, name, code ), units_of_measure ( id, code, name )',
    )
    .order('item_code')
    .range(page * pageSize, page * pageSize + pageSize);
  if (filters.itemType) q = q.eq('item_type', filters.itemType);
  if (filters.status) q = q.eq('status', filters.status);
  const s = filters.search?.trim();
  if (s) {
    const pat = `%${s.replace(/[%,()]/g, '')}%`;
    q = q.or(`name.ilike.${pat},item_code.ilike.${pat},description.ilike.${pat}`);
  }
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load items.');
  const rows = (data ?? []) as ItemRow[];
  return { rows, hasMore: rows.length > pageSize };
}

export async function fetchItem(id: string): Promise<ItemRow | null> {
  const { data, error } = await supabase
    .from('items')
    .select('*, product_categories ( id, name, code ), units_of_measure ( id, code, name )')
    .eq('id', id)
    .maybeSingle();
  if (error) throw toAppError(error, 'Could not load the item.');
  return (data ?? null) as ItemRow | null;
}

export async function createItem(payload: {
  name: string;
  item_type: string;
  category_id: string | null;
  unit_id: string;
  description: string | null;
  barcode: string | null;
  min_stock: number;
  reorder_level: number;
  requires_lot: boolean;
  shelf_life_days: number | null;
}): Promise<Item> {
  const { data, error } = await supabase.from('items').insert(payload).select().single();
  if (error) throw toAppError(error, 'Could not create the item.');
  return data as Item;
}

export async function updateItem(
  id: string,
  changes: Partial<Omit<Item, 'id' | 'item_code' | 'created_at'>>,
): Promise<Item> {
  const { data, error } = await supabase
    .from('items')
    .update(changes)
    .eq('id', id)
    .select()
    .single();
  if (error) throw toAppError(error, 'Could not update the item.');
  return data as Item;
}

export type BalanceFilters = {
  factoryIds: string[];
  warehouseId?: string;
  locationId?: string;
  categoryId?: string;
  search?: string;
  lotNumber?: string;
  page?: number;
};

export async function fetchInventoryBalances(
  filters: BalanceFilters,
): Promise<{ rows: InventoryBalanceRow[]; hasMore: boolean }> {
  const pageSize = 50;
  const page = filters.page ?? 0;
  let q = supabase
    .from('inventory_balances')
    .select(
      `*,
       items ( id, item_code, name, min_stock, reorder_level, unit_id, item_type, product_categories ( id, code, name ), units_of_measure ( id, code, name ) ),
       factories ( id, code, name ),
       warehouses ( id, code, name ),
       warehouse_locations ( id, name ),
       inventory_lots ( id, lot_number, expiry_date, status )`,
    )
    .order('updated_at', { ascending: false })
    .range(page * pageSize, page * pageSize + pageSize);
  if (filters.factoryIds.length) q = q.in('factory_id', filters.factoryIds);
  if (filters.warehouseId) q = q.eq('warehouse_id', filters.warehouseId);
  if (filters.locationId) q = q.eq('location_id', filters.locationId);
  if (filters.categoryId) q = q.eq('items.category_id', filters.categoryId);
  if (filters.lotNumber) q = q.eq('inventory_lots.lot_number', filters.lotNumber);
  const s = filters.search?.trim();
  if (s) {
    const pat = `%${s.replace(/[%,()]/g, '')}%`;
    q = q.or(`items.name.ilike.${pat},items.item_code.ilike.${pat}`);
  }
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load inventory.');
  const rows = ((data ?? []) as unknown as (InventoryBalanceRow & {
    items: { units_of_measure?: InventoryBalanceRow['units_of_measure'] } | null;
  })[])
    .filter((r) => r.items !== null)
    .map((r) => ({ ...r, units_of_measure: r.items?.units_of_measure ?? null }));
  return { rows, hasMore: rows.length > pageSize };
}

export async function fetchItemBalances(itemId: string): Promise<InventoryBalanceRow[]> {
  const { data, error } = await supabase
    .from('inventory_balances')
    .select(
      `*,
       items ( id, item_code, name, min_stock, reorder_level, unit_id, item_type, units_of_measure ( id, code, name ) ),
       factories ( id, code, name ),
       warehouses ( id, code, name ),
       warehouse_locations ( id, name ),
       inventory_lots ( id, lot_number, expiry_date, status )`,
    )
    .eq('item_id', itemId)
    .order('updated_at', { ascending: false });
  if (error) throw toAppError(error, 'Could not load the item’s stock.');
  return ((data ?? []) as unknown as (InventoryBalanceRow & {
    items: { units_of_measure?: InventoryBalanceRow['units_of_measure'] } | null;
  })[])
    .filter((r) => r.items !== null)
    .map((r) => ({ ...r, units_of_measure: r.items?.units_of_measure ?? null }));
}

export async function fetchItemMovements(
  itemId: string,
  page: number,
): Promise<{ rows: InventoryMovementRow[]; hasMore: boolean }> {
  const pageSize = 20;
  const q = supabase
    .from('inventory_movements')
    .select(
      `*,
       items ( id, item_code, name ),
       warehouses ( id, name ),
       warehouse_locations ( id, name ),
       inventory_lots ( id, lot_number ),
       profiles ( id, full_name )`,
    )
    .eq('item_id', itemId)
    .order('created_at', { ascending: false })
    .range(page * pageSize, page * pageSize + pageSize);
  const { data, error } = await q;
  if (error) throw toAppError(error, 'Could not load the movement history.');
  const rows = (data ?? []) as InventoryMovementRow[];
  return { rows, hasMore: rows.length > pageSize };
}

export async function fetchInventorySummary(
  factoryIds: string[],
): Promise<InventorySummary> {
  let bq = supabase
    .from('inventory_balances')
    .select(
      'quantity, avg_unit_cost, item_id, factory_id, items ( id, name, item_code, min_stock, reorder_level )',
    );
  if (factoryIds.length) bq = bq.in('factory_id', factoryIds);
  const { data: balances, error: e1 } = await bq;
  if (e1) throw toAppError(e1, 'Could not load inventory summary.');

  let lq = supabase
    .from('inventory_lots')
    .select('quantity, expiry_date, lot_number, item_id, items ( id, name )')
    .gt('quantity', 0)
    .not('expiry_date', 'is', null);
  if (factoryIds.length) lq = lq.in('factory_id', factoryIds);
  const { data: lots, error: e2 } = await lq;
  if (e2) throw toAppError(e2, 'Could not load expiry data.');

  const today = new Date().toISOString().slice(0, 10);
  const nearLimit = new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10);

  type Bal = {
    quantity: number;
    avg_unit_cost: number;
    item_id: string;
    factory_id: string;
    items: { id: string; name: string; item_code: string; min_stock: number; reorder_level: number } | null;
  };
  const perItem = new Map<string, StockAlert>();
  let totalValue = 0;
  const stockedItems = new Set<string>();
  for (const b of (balances ?? []) as unknown as Bal[]) {
    totalValue += b.quantity * b.avg_unit_cost;
    if (b.quantity > 0) stockedItems.add(b.item_id);
    const key = `${b.item_id}:${b.factory_id}`;
    const prev = perItem.get(key);
    if (prev) {
      prev.quantity += b.quantity;
    } else {
      perItem.set(key, {
        item_id: b.item_id,
        item_name: b.items?.name ?? '',
        item_code: b.items?.item_code ?? '',
        factory_id: b.factory_id,
        quantity: b.quantity,
        min_stock: b.items?.min_stock ?? 0,
        reorder_level: b.items?.reorder_level ?? 0,
      });
    }
  }

  const lowStock: StockAlert[] = [];
  const criticalStock: StockAlert[] = [];
  for (const a of perItem.values()) {
    if (a.quantity <= a.min_stock) criticalStock.push(a);
    else if (a.quantity <= a.reorder_level) lowStock.push(a);
  }

  type Lot = {
    quantity: number;
    expiry_date: string | null;
    lot_number: string;
    item_id: string;
    items: { id: string; name: string } | null;
  };
  const nearExpiry: ExpiryAlert[] = [];
  const expired: ExpiryAlert[] = [];
  for (const l of (lots ?? []) as unknown as Lot[]) {
    if (!l.expiry_date) continue;
    const alert: ExpiryAlert = {
      item_id: l.item_id,
      item_name: l.items?.name ?? '',
      lot_number: l.lot_number,
      expiry_date: l.expiry_date,
      quantity: l.quantity,
    };
    if (l.expiry_date < today) expired.push(alert);
    else if (l.expiry_date <= nearLimit) nearExpiry.push(alert);
  }

  return {
    totalValue,
    stockedItems: stockedItems.size,
    lowStock,
    criticalStock,
    nearExpiry,
    expired,
  };
}

function refNumber(prefix: string): string {
  const d = new Date();
  const ymd = `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, '0')}${String(d.getDate()).padStart(2, '0')}`;
  const rand = Math.floor(Math.random() * 900000 + 100000);
  return `${prefix}-${ymd}-${rand}`;
}

export async function postStockMovement(payload: {
  item_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  lot_number: string | null;
  expiry_date: string | null;
  movement_type: string;
  direction: 'in' | 'out';
  quantity: number;
  unit_cost: number | null;
  reference_type: string;
  reference_number?: string;
  movement_date: string;
  notes: string | null;
}): Promise<string> {
  const { data, error } = await supabase.rpc('post_stock_movement', {
    p_item_id: payload.item_id,
    p_factory_id: payload.factory_id,
    p_warehouse_id: payload.warehouse_id,
    p_location_id: payload.location_id,
    p_lot_number: payload.lot_number,
    p_expiry_date: payload.expiry_date,
    p_movement_type: payload.movement_type,
    p_direction: payload.direction,
    p_quantity: payload.quantity,
    p_unit_cost: payload.unit_cost,
    p_reference_type: payload.reference_type,
    p_reference_number:
      payload.reference_number ??
      refNumber(payload.reference_type.slice(0, 2).toUpperCase()),
    p_movement_date: payload.movement_date,
    p_notes: payload.notes,
  });
  if (error) throw toAppError(error, 'Could not post the stock movement.');
  return data as string;
}

export async function postStockTransfer(payload: {
  item_id: string;
  from_factory_id: string;
  from_warehouse_id: string;
  from_location_id: string;
  to_factory_id: string;
  to_warehouse_id: string;
  to_location_id: string;
  lot_number: string | null;
  quantity: number;
  notes: string | null;
}): Promise<{ out_id: string; in_id: string }> {
  const { data, error } = await supabase.rpc('post_stock_transfer', {
    p_item_id: payload.item_id,
    p_from_factory_id: payload.from_factory_id,
    p_from_warehouse_id: payload.from_warehouse_id,
    p_from_location_id: payload.from_location_id,
    p_to_factory_id: payload.to_factory_id,
    p_to_warehouse_id: payload.to_warehouse_id,
    p_to_location_id: payload.to_location_id,
    p_lot_number: payload.lot_number,
    p_quantity: payload.quantity,
    p_reference_number: refNumber('ST'),
    p_notes: payload.notes,
  });
  if (error) throw toAppError(error, 'Could not post the stock transfer.');
  return data as { out_id: string; in_id: string };
}

export async function reverseMovement(movementId: string): Promise<string> {
  const { data, error } = await supabase.rpc('reverse_stock_movement', {
    p_movement_id: movementId,
  });
  if (error) throw toAppError(error, 'Could not reverse the movement.');
  return data as string;
}

export async function createWarehouseLocation(
  warehouseId: string,
  name: string,
): Promise<void> {
  const { error } = await supabase
    .from('warehouse_locations')
    .insert({ warehouse_id: warehouseId, name });
  if (error) throw toAppError(error, 'Could not create the warehouse location.');
}
