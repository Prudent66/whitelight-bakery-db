import type { FactoryRow, Scope } from '../types';

export function scopeLabelText(scope: Scope, factories: FactoryRow[]): string {
  if (scope.type === 'all') {
    return `Company — All ${factories.length} Factories`;
  }
  if (scope.type === 'factory') {
    const f = factories.find((x) => x.id === scope.factoryId);
    return f ? f.name : 'Selected Factory';
  }
  return `Selected Factories (${scope.factoryIds.length})`;
}
