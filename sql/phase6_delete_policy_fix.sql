-- ============================================================
-- PHASE 6 FIX: guarded DELETE policies so the client-side rollback
-- in createRecipe/createRecipeVersion can remove an aborted recipe.
-- Deletion is only allowed for recipes with NO non-draft versions
-- and NO production batches (i.e. no business history), and only
-- for users with recipes.manage in scope. Draft versions can be
-- deleted only when unused by batches.
-- ============================================================

create policy recipes_delete on public.recipes
  for delete to authenticated using (
    public.has_permission('recipes.manage')
    and public.can_access_factory(factory_id)
    and not exists (
      select 1 from public.recipe_versions v
      where v.recipe_id = id and v.status <> 'draft'
    )
    and not exists (select 1 from public.production_batches b where b.recipe_id = id)
  );

create policy rv_delete on public.recipe_versions
  for delete to authenticated using (
    status = 'draft'
    and exists (
      select 1 from public.recipes r
      where r.id = recipe_id
        and public.has_permission('recipes.manage')
        and public.can_access_factory(r.factory_id)
    )
    and not exists (select 1 from public.production_batches b where b.recipe_version_id = id)
  );
