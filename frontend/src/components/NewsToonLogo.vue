<template>
  <span class="brand"><span aria-hidden="true">NT</span>뉴스툰</span>
</template>

<style scoped>
.brand { display: flex; align-items: center; gap: 8px; font-size: 23px; font-weight: 850; letter-spacing: -.06em; white-space: nowrap; }
.brand span { display: grid; place-items: center; background: #2477f3; color: white; width: 36px; height: 36px; border-radius: 12px 12px 12px 4px; font-size: 17px; letter-spacing: -.05em; }
@media (max-width: 640px) {
  .brand { font-size: 19px; gap: 6px; }
  .brand span { width: 30px; height: 30px; font-size: 15px; border-radius: 10px 10px 10px 4px; }
}
</style>
