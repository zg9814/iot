<template>
  <router-view />
</template>

<script setup>
</script>

<style>
:root {
  --el-color-primary: #2f7650;
  --el-color-primary-light-3: #5d9174;
  --el-color-primary-light-5: #85aa96;
  --el-color-primary-light-7: #b4cdbf;
  --el-color-primary-light-8: #d2e1d8;
  --el-color-primary-light-9: #edf4f0;
  --el-color-primary-dark-2: #255e40;
  --el-border-radius-base: 5px;
  --el-border-radius-small: 4px;
  --el-font-size-base: 13px;
  --el-border-color: #dce2e4;
  --el-border-color-light: #e6eaec;
  --el-fill-color-light: #f6f8f8;
  --el-text-color-primary: #2b383e;
  --el-text-color-regular: #4f5e64;
}
* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}
body {
  font-family: Inter, 'Segoe UI', 'PingFang SC', 'Microsoft YaHei', Arial, sans-serif;
  background: #f3f5f6;
  color: #2b383e;
  letter-spacing: 0;
  -webkit-font-smoothing: antialiased;
}
.el-card {
  border-radius: 6px;
  border-color: #dfe4e6;
  box-shadow: none !important;
}
.el-dialog {
  border-radius: 6px;
}
.el-table {
  border-radius: 4px;
}
.el-button {
  font-weight: 500;
  letter-spacing: 0;
}
.el-input__wrapper,
.el-select__wrapper {
  box-shadow: 0 0 0 1px #d8dfe2 inset;
}
.el-table th.el-table__cell {
  background: #f7f9f9;
  color: #657278;
}
.el-tabs__item {
  letter-spacing: 0;
}
</style>
