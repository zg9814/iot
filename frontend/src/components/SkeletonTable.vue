<template>
  <div class="skeleton-table">
    <el-skeleton :rows="rows" animated :loading="true" />
  </div>
</template>

<script setup>
defineProps({
  rows: { type: Number, default: 6 }
})
</script>

<style scoped>
.skeleton-table {
  padding: 8px 0;
}
</style>
