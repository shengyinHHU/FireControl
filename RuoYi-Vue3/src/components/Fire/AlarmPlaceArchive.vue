<template>
<el-button :disabled="!canFire('places') || busy" :loading="busy" @click="openArchive">场所档案</el-button>
<el-dialog v-model="choosing" title="选择场所档案" width="680px" class="fire-dialog" append-to-body>
<p>请核对警情地址：{{ address || '未提供' }}。候选仅来自重点企业、居民小区、综合商业体、养老机构。</p>
<div style="display:flex;gap:8px"><el-input v-model="keyword" maxlength="100" placeholder="搜索场所名称或地址" @keyup.enter="search"/><el-button :disabled="busy" @click="search">搜索</el-button></div>
<p v-if="error" role="alert">{{ error }}</p>
<article v-for="p in candidates" :key="p.placeId" style="padding:14px 0;border-bottom:1px solid #28556b">
<strong>{{ p.name }}</strong><p>{{ p.address || '未登记地址' }}</p><p>{{ p.reasons.join('；') }}</p>
<el-button :disabled="busy" @click="view(p)">查看档案</el-button>
<el-button v-if="alarmId.startsWith('119:') && auth.hasPermi('fire:alarms:edit')" :disabled="busy" @click="confirm(p)">确认事发场所并打开</el-button>
</article>
<p v-if="!busy && !error && !candidates.length">未找到可靠候选，请搜索或补充场所档案。</p>
</el-dialog>
<PlaceDetail v-model="archiveOpen" :place-id="selectedId" />
</template>
<script setup>
import { ref } from 'vue'
import request from '@/utils/request'
import auth from '@/plugins/auth'
import { canFire } from '@/api/fire/access'
import PlaceDetail from './PlaceDetail.vue'
const props=defineProps({alarmId:{type:String,required:true},address:String})
const emit=defineEmits(['changed'])
const choosing=ref(false),archiveOpen=ref(false),selectedId=ref(''),keyword=ref(''),candidates=ref([]),error=ref(''),busy=ref(false)
const url=()=>'/fire/alarms/'+encodeURIComponent(props.alarmId)+'/place-link'
async function fetchCandidates(autoOpen=false){
 if(busy.value)return
 busy.value=true;error.value=''
 try{const r=await request({url:url(),params:{keyword:keyword.value}});candidates.value=r.data.candidates;
 if(autoOpen && r.data.selected){view(r.data.selected)}else choosing.value=true;
 }catch(e){choosing.value=true;candidates.value=[];error.value=e.message||'读取场所失败'}finally{busy.value=false}
}
function openArchive(){keyword.value='';fetchCandidates(true)}
function search(){fetchCandidates(false)}
function view(p){selectedId.value=String(p.placeId);archiveOpen.value=true}
async function confirm(p){if(busy.value)return;busy.value=true;error.value='';try{await request({url:url(),method:'put',data:{placeId:p.placeId}});choosing.value=false;view(p);emit('changed')}catch(e){error.value=e.message||'保存失败'}finally{busy.value=false}}
</script>
