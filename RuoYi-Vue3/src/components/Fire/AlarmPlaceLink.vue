<template>
<section class="place-link" v-loading="loading">
<h3>关联场所与联系人</h3>
<p>根据名称、地址及有效坐标推荐，请核实后确认关联。</p>
<p v-if="error" role="alert">{{ error }} <el-button @click="load">重试</el-button></p>
<article v-if="selected">
<strong>当前关联：{{ selected.name }}</strong><p>{{ selected.address }}</p>
<div v-for="c in selected.contacts" :key="c.contactId" class="contact">
<span>{{ c.contactName || '未填写姓名' }} · {{ c.contactRole || '联系人' }} · {{ c.phone || '未填写电话' }}</span>
<ContactDialLink :name="c.contactName" :phone="c.phone" />
<el-button v-if="canFire('sms','send')" link :disabled="!c.phone" @click="sms(c,$event)">发送短信</el-button>
</div>
<p v-if="!selected.contacts.length">该场所暂无有效联系人，请完善场所档案。</p>
</article>
<div class="search"><el-input v-model="keyword" placeholder="候选不合适？搜索场所名称或地址" maxlength="100" @keyup.enter="load"/><el-button :disabled="loading || saving" @click="load">搜索</el-button><el-button :disabled="loading || saving" @click="keyword='';load()">重新推荐</el-button></div>
<article v-for="(p,i) in candidates" :key="p.placeId">
<strong>{{ i+1 }}. {{ p.name }}</strong><p>{{ p.address || '未登记地址' }}</p>
<p class="reason">{{ p.reasons.join('；') }}</p>
<p v-for="c in p.contacts" :key="c.contactId">{{ c.contactName || '未填写姓名' }} · {{ c.contactRole || '联系人' }} · {{ c.phone || '未填写电话' }}</p>
<p v-if="!p.contacts.length">暂无有效联系人</p>
<el-button v-if="auth.hasPermi('fire:alarms:edit')" :disabled="saving || selected?.placeId === p.placeId" @click="confirm(p)">确认关联此场所</el-button>
</article>
<p v-if="!loading && !error && !candidates.length">未找到合适场所，请手动搜索或补充场所档案。</p>
</section>
</template>
<script setup>
import { ref, watch, onBeforeUnmount } from 'vue'
import request from '@/utils/request'
import auth from '@/plugins/auth'
import { canFire } from '@/api/fire/access'
import { openSmsComposer } from '@/api/fire/smsComposer'
import ContactDialLink from './ContactDialLink.vue'
const props=defineProps({alarmId:{type:String,required:true}})
const keyword=ref(''),candidates=ref([]),selected=ref(null),error=ref(''),loading=ref(false),saving=ref(false)
let generation=0
const url=id=>'/fire/alarms/'+encodeURIComponent(id)+'/place-link'
async function load(){
 const g=++generation,id=props.alarmId
 loading.value=true;error.value=''
 try{const r=await request({url:url(id),params:{keyword:keyword.value.trim()}});if(g!==generation)return;candidates.value=r.data.candidates;selected.value=r.data.selected}
 catch(e){if(g===generation){error.value=e.message || '获取关联场所失败';candidates.value=[];selected.value=null}}
 finally{if(g===generation)loading.value=false}
}
async function confirm(p){
 if(saving.value)return
 const id=props.alarmId;saving.value=true;error.value=''
 try{await request({url:url(id),method:'put',data:{placeId:p.placeId}});if(id===props.alarmId)await load()}
 catch(e){if(id===props.alarmId)error.value=e.message || '关联保存失败'}
 finally{saving.value=false}
}
function sms(c,event){openSmsComposer({type:'placeContact',id:c.contactId,parentId:selected.value.placeId},event.currentTarget)}
watch(()=>props.alarmId,()=>{keyword.value='';selected.value=null;candidates.value=[];load()},{immediate:true})
onBeforeUnmount(()=>generation++)
</script>
<style scoped>
.place-link{margin:24px 0;padding:16px;border:1px solid #28556b;border-radius:6px;background:#0b2438;color:#d7e9f3}
.place-link h3{color:#69d7e9;margin-top:0}
.place-link p{line-height:1.7;overflow-wrap:anywhere}
article{padding:14px;margin:12px 0;border:1px solid #28556b;border-radius:5px;background:#102d43}
.reason{color:#9cc5d7;font-size:13px}
.search,.contact{display:flex;gap:10px;align-items:center;flex-wrap:wrap;margin-top:12px}
.search .el-input{flex:1;min-width:180px}
</style>
