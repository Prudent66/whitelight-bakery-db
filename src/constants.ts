export const EMPLOYMENT_STATUSES: { value: string; label: string }[] = [
  { value: 'active', label: 'Active' },
  { value: 'on_leave', label: 'On Leave' },
  { value: 'suspended', label: 'Suspended' },
  { value: 'resigned', label: 'Resigned' },
  { value: 'terminated', label: 'Terminated' },
  { value: 'retired', label: 'Retired' },
];

export const ATTENDANCE_STATUSES: { value: string; label: string }[] = [
  { value: 'present', label: 'Present' },
  { value: 'late', label: 'Late' },
  { value: 'absent', label: 'Absent' },
  { value: 'on_leave', label: 'On Leave' },
  { value: 'excused', label: 'Excused' },
  { value: 'off_day', label: 'Off Day' },
];

export const PERFORMANCE_STATUSES: { value: string; label: string }[] = [
  { value: 'excellent', label: 'Excellent' },
  { value: 'good', label: 'Good' },
  { value: 'satisfactory', label: 'Satisfactory' },
  { value: 'needs_improvement', label: 'Needs Improvement' },
  { value: 'unsatisfactory', label: 'Unsatisfactory' },
];

export const GENDERS: { value: string; label: string }[] = [
  { value: 'female', label: 'Female' },
  { value: 'male', label: 'Male' },
  { value: 'other', label: 'Other' },
  { value: 'prefer_not_to_say', label: 'Prefer not to say' },
];

export const JOB_POSITIONS: string[] = [
  'Owner',
  'Factory Manager',
  'Accountant',
  'Store Keeper',
  'Sales Manager',
  'Production Manager',
  'Production Supervisor',
  'Sales Officer',
  'HR Manager',
  'Payroll Officer',
  'Delivery Manager',
  'Driver',
  'QA Officer',
  'IT/System Administrator',
  'Baker',
  'Worker',
];

export const ITEM_TYPES: { value: string; label: string }[] = [
  { value: 'finished_product', label: 'Finished Product' },
  { value: 'raw_material', label: 'Raw Material' },
  { value: 'packaging', label: 'Packaging Material' },
  { value: 'maintenance', label: 'Maintenance Item' },
  { value: 'other', label: 'Other' },
];

export const MOVEMENT_TYPE_LABELS: Record<string, string> = {
  opening_stock: 'Opening Stock',
  purchase_receipt: 'Purchase Receipt',
  production_receipt: 'Production Receipt',
  production_consumption: 'Production Consumption',
  transfer_in: 'Transfer In',
  transfer_out: 'Transfer Out',
  sale: 'Sale',
  sales_return: 'Sales Return',
  adjustment: 'Adjustment',
  waste: 'Waste',
  other: 'Other',
};

export function formatMoney(value: number): string {
  return `₦${value.toLocaleString(undefined, { maximumFractionDigits: 2 })}`;
}

export function labelOf(list: { value: string; label: string }[], value: string): string {
  return list.find((x) => x.value === value)?.label ?? value;
}
