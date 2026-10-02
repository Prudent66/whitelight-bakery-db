export type ProfileStatus = 'active' | 'inactive' | 'suspended';

export type Role = {
  id: string;
  code: string;
  name: string;
  description: string | null;
  is_system: boolean;
};

export type Profile = {
  id: string;
  email: string | null;
  full_name: string;
  phone: string | null;
  role_id: string | null;
  factory_id: string | null;
  status: ProfileStatus;
  created_at: string;
  updated_at: string;
};

export type ProfileRow = Profile & {
  roles: Pick<Role, 'id' | 'code' | 'name'> | null;
  home_factory: Pick<Factory, 'id' | 'code' | 'name'> | null;
  factory_access: { factory_id: string }[];
};

export type Factory = {
  id: string;
  company_id: string;
  code: string;
  name: string;
  city: string | null;
  state: string | null;
  status: string;
};

export type FactoryRow = Factory & { warehouses: { id: string }[] };

export type Warehouse = {
  id: string;
  factory_id: string;
  code: string;
  name: string;
  responsible_person: string | null;
  location: string | null;
  status: string;
};

export type WarehouseLocation = {
  id: string;
  warehouse_id: string;
  name: string;
  status: string;
};

export type AuditLog = {
  id: number;
  user_id: string | null;
  user_email: string | null;
  user_role: string | null;
  factory_id: string | null;
  action: string;
  module: string | null;
  record_id: string | null;
  previous_value: unknown;
  new_value: unknown;
  created_at: string;
};

export type Scope =
  | { type: 'all' }
  | { type: 'factory'; factoryId: string }
  | { type: 'multi'; factoryIds: string[] };

export type SessionUser = {
  session: import('@supabase/supabase-js').Session | null;
};

// ---------- Phase 2: employees, departments, attendance, performance ----------

export type Department = {
  id: string;
  name: string;
  description: string | null;
  status: string;
};

export type EmploymentStatus =
  | 'active'
  | 'on_leave'
  | 'suspended'
  | 'resigned'
  | 'terminated'
  | 'retired';

export type Employee = {
  id: string;
  employee_number: string;
  factory_id: string;
  department_id: string | null;
  supervisor_id: string | null;
  user_id: string | null;
  first_name: string;
  last_name: string;
  gender: string | null;
  date_of_birth: string | null;
  phone: string | null;
  email: string | null;
  address: string | null;
  date_joined: string | null;
  position: string;
  employment_status: EmploymentStatus;
  emergency_contact: string | null;
  notes: string | null;
  created_at: string;
  updated_at: string;
};

export type EmployeeRow = Employee & {
  departments: Pick<Department, 'id' | 'name'> | null;
  supervisor: Pick<Employee, 'id' | 'first_name' | 'last_name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
};

export type AttendanceStatus =
  | 'present'
  | 'absent'
  | 'late'
  | 'on_leave'
  | 'excused'
  | 'off_day';

export type AttendanceRecord = {
  id: string;
  employee_id: string;
  factory_id: string;
  work_date: string;
  status: AttendanceStatus;
  check_in: string | null;
  check_out: string | null;
  notes: string | null;
  is_correction: boolean;
  created_at: string;
  updated_at: string;
};

export type AttendanceRecordRow = AttendanceRecord & {
  employees: Pick<Employee, 'id' | 'employee_number' | 'first_name' | 'last_name' | 'position' | 'factory_id'> | null;
};

export type PerformanceStatus =
  | 'excellent'
  | 'good'
  | 'satisfactory'
  | 'needs_improvement'
  | 'unsatisfactory';

export type PerformanceRecord = {
  id: string;
  employee_id: string;
  factory_id: string;
  review_period: string;
  reviewer_id: string | null;
  performance_status: PerformanceStatus;
  goals: string | null;
  comments: string | null;
  notes: string | null;
  created_at: string;
  updated_at: string;
};

export type PerformanceRecordRow = PerformanceRecord & {
  employees: Pick<Employee, 'id' | 'employee_number' | 'first_name' | 'last_name' | 'position'> | null;
  reviewer: Pick<Profile, 'id' | 'full_name'> | null;
};

// ---------- Phase 3: inventory ----------

export type UnitOfMeasure = {
  id: string;
  code: string;
  name: string;
  description: string | null;
  status: string;
};

export type ProductCategory = {
  id: string;
  code: string;
  name: string;
  description: string | null;
  status: string;
};

export type ItemType =
  | 'finished_product'
  | 'raw_material'
  | 'packaging'
  | 'maintenance'
  | 'other';

export type Item = {
  id: string;
  item_code: string;
  name: string;
  category_id: string | null;
  item_type: ItemType;
  unit_id: string;
  description: string | null;
  barcode: string | null;
  min_stock: number;
  reorder_level: number;
  requires_lot: boolean;
  shelf_life_days: number | null;
  status: 'active' | 'inactive';
  created_at: string;
  updated_at: string;
};

export type ItemRow = Item & {
  product_categories: Pick<ProductCategory, 'id' | 'name' | 'code'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
};

export type InventoryLot = {
  id: string;
  lot_number: string;
  item_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string | null;
  quantity: number;
  unit_cost: number;
  received_date: string;
  expiry_date: string | null;
  status: 'active' | 'depleted' | 'expired' | 'quarantined';
};

export type InventoryBalance = {
  id: string;
  item_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  lot_id: string | null;
  quantity: number;
  avg_unit_cost: number;
  created_at: string;
  updated_at: string;
};

export type InventoryBalanceRow = InventoryBalance & {
  items: Pick<Item, 'id' | 'item_code' | 'name' | 'min_stock' | 'reorder_level' | 'unit_id' | 'item_type'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'code' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
  inventory_lots: Pick<InventoryLot, 'id' | 'lot_number' | 'expiry_date' | 'status'> | null;
};

export type MovementType =
  | 'opening_stock'
  | 'purchase_receipt'
  | 'production_receipt'
  | 'production_consumption'
  | 'transfer_in'
  | 'transfer_out'
  | 'sale'
  | 'sales_return'
  | 'adjustment'
  | 'waste'
  | 'other';

export type InventoryMovement = {
  id: string;
  movement_type: MovementType;
  direction: 'in' | 'out';
  item_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  lot_id: string | null;
  quantity: number;
  unit_cost: number;
  total_cost: number;
  reference_type: string | null;
  reference_number: string | null;
  movement_date: string;
  status: 'draft' | 'posted' | 'cancelled' | 'reversed';
  reversed_by_movement_id: string | null;
  notes: string | null;
  created_by: string | null;
  posted_at: string | null;
  created_at: string;
  updated_at: string;
};

export type InventoryMovementRow = InventoryMovement & {
  items: Pick<Item, 'id' | 'item_code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code'> | null;
  inventory_lots: Pick<InventoryLot, 'id' | 'lot_number'> | null;
  profiles: Pick<Profile, 'id' | 'full_name'> | null;
};

export type StockAlert = {
  item_id: string;
  item_name: string;
  item_code: string;
  factory_id: string;
  quantity: number;
  min_stock: number;
  reorder_level: number;
};

export type ExpiryAlert = {
  item_id: string;
  item_name: string;
  lot_number: string;
  expiry_date: string;
  quantity: number;
};

export type InventorySummary = {
  totalValue: number;
  stockedItems: number;
  lowStock: StockAlert[];
  criticalStock: StockAlert[];
  nearExpiry: ExpiryAlert[];
  expired: ExpiryAlert[];
};

// ---------- Phase 4: purchasing & suppliers ----------

export type Supplier = {
  id: string;
  supplier_code: string;
  supplier_name: string;
  contact_person: string | null;
  phone: string | null;
  email: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  payment_terms: string | null;
  notes: string | null;
  status: 'active' | 'inactive';
  created_at: string;
  updated_at: string;
};

export type POStatus =
  | 'draft'
  | 'submitted'
  | 'approved'
  | 'partially_received'
  | 'fully_received'
  | 'cancelled';

export type PurchaseOrder = {
  id: string;
  po_number: string;
  supplier_id: string;
  factory_id: string;
  order_date: string;
  expected_date: string | null;
  status: POStatus;
  notes: string | null;
  created_by: string | null;
  approved_by: string | null;
  approved_at: string | null;
  created_at: string;
  updated_at: string;
};

export type PurchaseOrderRow = PurchaseOrder & {
  suppliers: Pick<Supplier, 'id' | 'supplier_code' | 'supplier_name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  creator: Pick<Profile, 'id' | 'full_name'> | null;
};

export type PurchaseOrderItem = {
  id: string;
  po_id: string;
  item_id: string;
  quantity: number;
  unit_id: string;
  unit_price: number;
  quantity_received: number;
  notes: string | null;
};

export type PurchaseOrderItemRow = PurchaseOrderItem & {
  items: Pick<Item, 'id' | 'item_code' | 'name' | 'requires_lot'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
};

export type GoodsReceipt = {
  id: string;
  grn_number: string;
  po_id: string;
  supplier_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  receipt_date: string;
  status: 'draft' | 'posted' | 'cancelled' | 'reversed';
  notes: string | null;
  received_by: string | null;
  posted_at: string | null;
  created_at: string;
  updated_at: string;
};

export type GoodsReceiptRow = GoodsReceipt & {
  purchase_orders: Pick<PurchaseOrder, 'id' | 'po_number'> | null;
  suppliers: Pick<Supplier, 'id' | 'supplier_code' | 'supplier_name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
};

export type GoodsReceiptLine = {
  id: string;
  receipt_id: string;
  po_item_id: string;
  item_id: string;
  quantity_received: number;
  quantity_rejected: number;
  accepted_quantity: number;
  unit_cost: number;
  lot_number: string | null;
  expiry_date: string | null;
  notes: string | null;
};

export type GoodsReceiptLineRow = GoodsReceiptLine & {
  items: Pick<Item, 'id' | 'item_code' | 'name'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code'> | null;
};

export type SupplierInvoice = {
  id: string;
  supplier_id: string;
  factory_id: string;
  po_id: string | null;
  grn_id: string | null;
  invoice_number: string;
  invoice_date: string;
  due_date: string | null;
  subtotal: number;
  other_charges: number;
  total_amount: number;
  paid_amount: number;
  status: 'unpaid' | 'partially_paid' | 'paid' | 'cancelled';
  notes: string | null;
  created_by: string | null;
  created_at: string;
  updated_at: string;
};

export type SupplierInvoiceRow = SupplierInvoice & {
  suppliers: Pick<Supplier, 'id' | 'supplier_code' | 'supplier_name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  purchase_orders: Pick<PurchaseOrder, 'id' | 'po_number'> | null;
};

export type SupplierPayment = {
  id: string;
  payment_number: string;
  supplier_id: string;
  factory_id: string;
  invoice_id: string;
  payment_date: string;
  amount: number;
  payment_method: string;
  notes: string | null;
  created_by: string | null;
  created_at: string;
};

export type SupplierPaymentRow = SupplierPayment & {
  suppliers: Pick<Supplier, 'id' | 'supplier_code' | 'supplier_name'> | null;
  supplier_invoices: Pick<SupplierInvoice, 'id' | 'invoice_number'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
};

export type PurchaseReturn = {
  id: string;
  return_number: string;
  supplier_id: string;
  grn_id: string | null;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  item_id: string;
  quantity: number;
  unit_cost: number;
  lot_number: string | null;
  reason: string;
  status: 'draft' | 'posted' | 'cancelled';
  notes: string | null;
  created_by: string | null;
  posted_at: string | null;
  created_at: string;
  updated_at: string;
};

export type PurchaseReturnRow = PurchaseReturn & {
  suppliers: Pick<Supplier, 'id' | 'supplier_code' | 'supplier_name'> | null;
  items: Pick<Item, 'id' | 'item_code' | 'name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
};

export type SupplierBalance = {
  supplier_id: string;
  total_invoiced: number;
  total_paid: number;
  outstanding: number;
  overdue_amount: number;
};

export type PurchasingSummary = {
  activeSuppliers: number;
  posAwaitingApproval: number;
  partiallyReceived: number;
  purchasesThisMonth: number;
  unpaidInvoices: number;
  unpaidAmount: number;
  overdueAmount: number;
};

// ---------- Phase 5: customers, sales, payments, returns ----------

export type CustomerType = 'walk_in' | 'distributor' | 'retailer' | 'supermarket' | 'business';

export type Customer = {
  id: string;
  customer_code: string;
  customer_name: string;
  customer_type: CustomerType;
  contact_person: string | null;
  phone: string | null;
  email: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  credit_enabled: boolean;
  credit_limit: number;
  payment_terms: string | null;
  notes: string | null;
  status: 'active' | 'inactive';
  created_by: string | null;
  created_at: string;
  updated_at: string;
};

export type CustomerBalance = {
  customer_id: string;
  total_sales: number;
  total_paid: number;
  total_returns: number;
  outstanding: number;
  overdue_amount: number;
  sale_count: number;
  last_sale_date: string | null;
};

export type CustomerRow = Customer & {
  factories?: Pick<Factory, 'id' | 'code' | 'name'>[] | null;
};

export type SaleStatus =
  | 'draft'
  | 'confirmed'
  | 'partially_fulfilled'
  | 'fully_fulfilled'
  | 'cancelled'
  | 'reversed';

export type PaymentStatus = 'unpaid' | 'partially_paid' | 'paid';

export type Sale = {
  id: string;
  sale_number: string;
  customer_id: string;
  factory_id: string;
  sale_type: 'direct' | 'credit' | 'order';
  sale_date: string;
  due_date: string | null;
  requested_delivery_date: string | null;
  status: SaleStatus;
  payment_status: PaymentStatus;
  subtotal: number;
  discount_amount: number;
  total_amount: number;
  paid_amount: number;
  returned_amount: number;
  notes: string | null;
  created_by: string | null;
  confirmed_by: string | null;
  confirmed_at: string | null;
  created_at: string;
  updated_at: string;
};

export type SaleRow = Sale & {
  customers: Pick<Customer, 'id' | 'customer_code' | 'customer_name' | 'customer_type'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  creator: Pick<Profile, 'id' | 'full_name'> | null;
};

export type SaleLine = {
  id: string;
  sale_id: string;
  item_id: string;
  quantity: number;
  unit_id: string;
  unit_price: number;
  line_discount: number;
  line_total: number;
  quantity_fulfilled: number;
  quantity_returned: number;
  notes: string | null;
  items: Pick<Item, 'id' | 'item_code' | 'name' | 'requires_lot'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
};

export type SaleFulfillment = {
  id: string;
  fulfillment_number: string;
  sale_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  fulfillment_date: string;
  status: 'draft' | 'posted' | 'cancelled' | 'reversed';
  notes: string | null;
  created_by: string | null;
  posted_at: string | null;
  created_at: string;
  updated_at: string;
};

export type SaleFulfillmentRow = SaleFulfillment & {
  sales_orders: Pick<Sale, 'id' | 'sale_number'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
};

export type SaleFulfillmentLine = {
  id: string;
  fulfillment_id: string;
  sale_line_id: string;
  item_id: string;
  quantity: number;
  lot_number: string | null;
  notes: string | null;
};

export type SaleFulfillmentLineRow = SaleFulfillmentLine & {
  items: Pick<Item, 'id' | 'item_code' | 'name'> | null;
};

export type CustomerPayment = {
  id: string;
  payment_number: string;
  customer_id: string;
  factory_id: string;
  sale_id: string;
  payment_date: string;
  amount: number;
  payment_method: string;
  reference: string | null;
  notes: string | null;
  created_by: string | null;
  created_at: string;
};

export type CustomerPaymentRow = CustomerPayment & {
  customers: Pick<Customer, 'id' | 'customer_code' | 'customer_name'> | null;
  sales_orders: Pick<Sale, 'id' | 'sale_number'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
};

export type SalesReturn = {
  id: string;
  return_number: string;
  sale_id: string;
  sale_line_id: string;
  customer_id: string;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  item_id: string;
  quantity: number;
  unit_price: number;
  lot_number: string | null;
  reason: string;
  status: 'draft' | 'posted' | 'cancelled' | 'reversed';
  notes: string | null;
  created_by: string | null;
  posted_at: string | null;
  created_at: string;
  updated_at: string;
};

export type SalesReturnRow = SalesReturn & {
  sales_orders: Pick<Sale, 'id' | 'sale_number'> | null;
  customers: Pick<Customer, 'id' | 'customer_code' | 'customer_name'> | null;
  items: Pick<Item, 'id' | 'item_code' | 'name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
};

export type SalesSummary = {
  salesToday: number;
  salesThisMonth: number;
  salesCount: number;
  unpaidSales: number;
  partiallyPaidSales: number;
  outstandingAmount: number;
  overdueAmount: number;
  returnsThisMonth: number;
  returnsCount: number;
};

// ---------- Phase 6: recipes, production, waste, QC ----------

export type Recipe = {
  id: string;
  recipe_number: string;
  recipe_name: string;
  finished_item_id: string;
  factory_id: string;
  description: string | null;
  status: 'active' | 'inactive';
  notes: string | null;
  created_by: string | null;
  created_at: string;
  updated_at: string;
};

export type RecipeRow = Recipe & {
  items: Pick<Item, 'id' | 'item_code' | 'name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
};

export type RecipeVersion = {
  id: string;
  recipe_id: string;
  version_number: number;
  status: 'draft' | 'active' | 'superseded' | 'archived';
  yield_quantity: number;
  yield_unit_id: string;
  effective_from: string;
  notes: string | null;
  created_by: string | null;
  created_at: string;
  updated_at: string;
};

export type RecipeVersionRow = RecipeVersion & {
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
};

export type RecipeIngredient = {
  id: string;
  recipe_version_id: string;
  item_id: string;
  quantity: number;
  unit_id: string;
  sequence: number;
  is_optional: boolean;
  notes: string | null;
  items: Pick<Item, 'id' | 'item_code' | 'name' | 'requires_lot'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
};

export type ProductionPlan = {
  id: string;
  plan_number: string;
  factory_id: string;
  planned_date: string;
  recipe_id: string;
  recipe_version_id: string;
  target_quantity: number;
  unit_id: string;
  status: 'draft' | 'planned' | 'approved' | 'completed' | 'cancelled';
  notes: string | null;
  created_by: string | null;
  approved_by: string | null;
  approved_at: string | null;
  created_at: string;
  updated_at: string;
};

export type ProductionPlanRow = ProductionPlan & {
  recipes: Pick<Recipe, 'id' | 'recipe_number' | 'recipe_name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  recipe_versions: Pick<RecipeVersion, 'id' | 'version_number' | 'yield_quantity'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
};

export type ProductionBatch = {
  id: string;
  batch_number: string;
  production_plan_id: string | null;
  factory_id: string;
  warehouse_id: string;
  location_id: string;
  recipe_id: string;
  recipe_version_id: string;
  planned_quantity: number;
  actual_quantity: number;
  unit_id: string;
  batch_date: string;
  output_lot_number: string | null;
  output_movement_id: string | null;
  status: 'draft' | 'scheduled' | 'in_progress' | 'pending_qc' | 'completed' | 'cancelled' | 'reversed';
  notes: string | null;
  created_by: string | null;
  started_by: string | null;
  started_at: string | null;
  completed_by: string | null;
  completed_at: string | null;
  created_at: string;
  updated_at: string;
};

export type ProductionBatchRow = ProductionBatch & {
  recipes: Pick<Recipe, 'id' | 'recipe_number' | 'recipe_name'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
  recipe_versions: Pick<RecipeVersion, 'id' | 'version_number' | 'yield_quantity'> | null;
  units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
  production_plans: Pick<ProductionPlan, 'id' | 'plan_number'> | null;
};

export type BatchConsumption = {
  id: string;
  batch_id: string;
  item_id: string;
  warehouse_id: string;
  location_id: string;
  lot_number: string | null;
  quantity: number;
  unit_cost: number;
  movement_id: string;
  consumed_by: string | null;
  consumed_at: string;
  notes: string | null;
  items: (Pick<Item, 'id' | 'item_code' | 'name'> & {
    units_of_measure: Pick<UnitOfMeasure, 'id' | 'code' | 'name'> | null;
  }) | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
};

export type ProductionWaste = {
  id: string;
  waste_number: string;
  batch_id: string;
  item_id: string;
  warehouse_id: string;
  location_id: string;
  lot_number: string | null;
  quantity: number;
  unit_cost: number;
  reason: string;
  movement_id: string | null;
  status: 'draft' | 'posted' | 'cancelled';
  notes: string | null;
  created_by: string | null;
  posted_at: string | null;
  created_at: string;
  updated_at: string;
};

export type ProductionWasteRow = ProductionWaste & {
  production_batches: Pick<ProductionBatch, 'id' | 'batch_number'> | null;
  items: Pick<Item, 'id' | 'item_code' | 'name'> | null;
  warehouses: Pick<Warehouse, 'id' | 'name'> | null;
  warehouse_locations: Pick<WarehouseLocation, 'id' | 'name'> | null;
};

export type ProductionQcCheck = {
  id: string;
  batch_id: string;
  check_type: 'appearance' | 'weight' | 'packaging' | 'general_quality';
  result: 'pending' | 'passed' | 'failed' | 'conditional';
  quantity_checked: number;
  failed_quantity: number;
  remarks: string | null;
  checked_by: string | null;
  checked_at: string | null;
  created_at: string;
  updated_at: string;
};

export type ProductionSummary = {
  productionToday: number;
  productionThisMonth: number;
  batchesInProgress: number;
  batchesPendingQc: number;
  completedBatches: number;
  materialCostThisMonth: number;
  wasteValueThisMonth: number;
  wasteQtyThisMonth: number;
  failedQcBatches: number;
};

// ---------- Phase 7: expenses, payments, financial periods ----------

export type ExpenseCategory = {
  id: string;
  category_code: string;
  category_name: string;
  description: string | null;
  is_active: boolean;
  created_by: string | null;
  created_at: string;
  updated_at: string;
};

export type ExpenseStatus =
  | 'draft'
  | 'pending_approval'
  | 'approved'
  | 'rejected'
  | 'paid'
  | 'cancelled'
  | 'reversed';

export type Expense = {
  id: string;
  expense_number: string;
  factory_id: string;
  category_id: string;
  expense_date: string;
  description: string;
  amount: number;
  status: ExpenseStatus;
  payment_status: 'unpaid' | 'partially_paid' | 'paid';
  paid_amount: number;
  payment_method: string | null;
  payee: string | null;
  reference: string | null;
  notes: string | null;
  created_by: string | null;
  approved_by: string | null;
  approved_at: string | null;
  paid_at: string | null;
  created_at: string;
  updated_at: string;
};

export type ExpenseRow = Expense & {
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
  expense_categories: Pick<ExpenseCategory, 'id' | 'category_code' | 'category_name'> | null;
};

export type ExpensePayment = {
  id: string;
  payment_number: string;
  expense_id: string;
  factory_id: string;
  payment_date: string;
  amount: number;
  payment_method: string;
  reference: string | null;
  notes: string | null;
  created_by: string | null;
  status: 'posted' | 'reversed';
  created_at: string;
};

export type ExpensePaymentRow = ExpensePayment & {
  expenses: Pick<Expense, 'id' | 'expense_number' | 'description'> | null;
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
};

export type FinancialPeriod = {
  id: string;
  period_year: number;
  period_month: number;
  start_date: string;
  end_date: string;
  status: 'open' | 'finalized';
  finalized_by: string | null;
  finalized_at: string | null;
  created_at: string;
  updated_at: string;
};

export type ExpenseSummary = {
  expensesToday: number;
  expensesThisMonth: number;
  pendingApproval: number;
  approvedUnpaid: number;
  paidExpenses: number;
  outstandingAmount: number;
};

export type FinancialSummary = {
  salesThisMonth: number;
  customerPaymentsThisMonth: number;
  customerOutstanding: number;
  purchasesThisMonth: number;
  supplierPaymentsThisMonth: number;
  supplierOutstanding: number;
  productionMaterialCost: number;
  wasteCost: number;
  expensesThisMonth: number;
  expensePaymentsThisMonth: number;
};

// ---------- Phase 8: accounting ----------

export type Account = {
  id: string;
  account_code: string;
  account_name: string;
  account_type: 'asset' | 'liability' | 'equity' | 'revenue' | 'cogs' | 'expense';
  parent_account_id: string | null;
  normal_balance: 'debit' | 'credit';
  description: string | null;
  is_system_account: boolean;
  is_active: boolean;
  created_at: string;
  updated_at: string;
};

export type JournalEntry = {
  id: string;
  journal_number: string;
  journal_date: string;
  description: string;
  source_type: string;
  source_id: string | null;
  factory_id: string;
  status: 'draft' | 'posted' | 'reversed';
  total_debit: number;
  total_credit: number;
  reversal_of_id: string | null;
  posted_at: string | null;
  created_at: string;
};

export type JournalEntryRow = JournalEntry & {
  factories: Pick<Factory, 'id' | 'code' | 'name'> | null;
};

export type JournalLine = {
  id: string;
  journal_entry_id: string;
  account_id: string;
  debit: number;
  credit: number;
  description: string | null;
  factory_id: string;
  chart_of_accounts: Pick<Account, 'id' | 'account_code' | 'account_name'> | null;
};

export type AccountingMapping = {
  id: string;
  mapping_key: string;
  payment_method: string | null;
  debit_account_id: string;
  credit_account_id: string;
  is_active: boolean;
};

export type TrialBalanceRow = {
  account: Account;
  debit: number;
  credit: number;
};

export type AgingBucket = 'current' | 'd1_30' | 'd31_60' | 'd61_90' | 'd90plus';

export type AgingRow = {
  party_id: string;
  party_name: string;
  factory_name: string;
  outstanding: number;
  overdue: number;
  buckets: Record<AgingBucket, number>;
  oldest_due: string | null;
};
