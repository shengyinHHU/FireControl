<template>
  <section class="response-guide" aria-label="险情应对措施">
    <h3>险情应对措施</h3>
    <p class="scope">适用于九小场所火灾、居民小区火灾、电动车起火等火灾类突发事件。请根据现场核查结果选择处置类别。</p>
    <details><summary>查看处置参考</summary><h4>接报与研判</h4>
    <ol>
      <li>收到火情信息。</li>
      <li>开展信息研判：审核起火地点、起火物、有无人员被困、有无伤亡、火势大小、报警人联系方式，核查信息内容真伪。</li>
    </ol>
    </details>
    <label class="category-label" :for="selectId">处置类别</label>
    <select :id="selectId" :value="modelValue" :disabled="disabled" @change="$emit('update:modelValue', $event.target.value)">
      <option value="">请选择处置类别</option>
      <option value="普通事件">普通事件</option>
      <option value="一般及较大突发事件 / 敏感突发事件">一般及较大突发事件 / 敏感突发事件</option>
    </select>
    <details v-if="modelValue" class="branch" :class="{ elevated: modelValue !== '普通事件' }">
      <summary>{{ modelValue }} · 处置参考</summary>
      <template v-if="modelValue === '普通事件'">
        <p class="criteria">判定参考：初期小火、火势可控、无人员伤亡、无蔓延风险。</p>
        <ol>
          <li>核实火情详细信息。</li>
          <li>将情况报告值班领导审核。</li>
          <li>上报街道办事处总值班室、新区应急响应中心。</li>
          <li>持续跟踪火情处置进展，直至事件处置闭环。</li>
        </ol>
      </template>
      <template v-else>
        <p class="criteria">判定参考：火势较大、存在蔓延、有人员被困或受伤、九小场所内有易燃易爆品、集中小区多车连片起火等。</p>
        <ol>
          <li>立即报告站队领导、新区应急响应中心及消防、公安等相关部门。</li>
          <li>同步赶赴现场了解火情，配合消防等专业部门开展工作；在自身职责范围内做好疏散周边群众、隔离警戒、断电、引导救援力量、劝阻无关人员等先期处置，<strong>不违规开展专业灭火</strong>。</li>
          <li>电话、信息同步报送站主要领导、分管领导、有关队室负责人，并编制信息快报。</li>
          <li>由站带队领导审阅，再由主要领导审签。</li>
          <li>报送街道办事处总值班室、新区应急响应中心。</li>
          <li>持续跟踪火情处置进展，直至事件处置闭环。</li>
        </ol>
      </template>
      <p class="scope">以上为现场处置参考，不增加系统审批节点。系统统一按“处置提交 → 审批闭环”办理。</p>
    </details>
  </section>
</template>
<script setup>
import { getCurrentInstance } from 'vue'
defineProps({ modelValue: { type: String, default: '' }, disabled: Boolean })
defineEmits(['update:modelValue'])
const selectId = 'response-category-' + getCurrentInstance().uid
</script>
<style scoped>
.response-guide { margin: 20px 0 16px; padding: 16px; border: 1px solid #28556b; border-radius: 6px; background: #0b2438; color: #d7e9f3; line-height: 1.8; }
h3, h4 { margin: 0 0 8px; }
h3 { color: #69d7e9; font-size: 16px; }
h4 { font-size: 14px; }
.scope, .criteria { margin: 8px 0 12px; color: #a5c4d6; font-size: 13px; }
ol { margin: 8px 0 16px; padding-left: 24px; }
li { margin-bottom: 8px; overflow-wrap: anywhere; }
.category-label { display: block; margin-bottom: 6px; }
select { width: 100%; min-height: 40px; border: 1px solid #39829c; border-radius: 4px; padding: 8px; background: #102f46; color: #e0f5ff; font: inherit; }
select:focus-visible { outline: 2px solid #67d6ed; outline-offset: 2px; }
.branch { margin-top: 16px; padding: 14px; border-left: 3px solid #35c4d4; background: #102d43; }
.branch.elevated { border-left-color: #ffb765; }
strong { color: #ffd29c; }
</style>
