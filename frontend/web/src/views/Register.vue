<template>
  <div style="display: flex; justify-content: center; align-items: center;margin-top: 10px; ">
    <div style="width: 80%;display: flex;height: 500px;">
      <div  style="margin: 80px 60px;">
        <el-form :model="formData" ref="formRef" label-width="120px">
        <el-row :gutter="25">
          <el-col :span="10">
              <el-input style="margin-bottom: 15px;" placeholder="请输入登录用户名" v-model="formData.username"></el-input>
              <el-input style="margin-bottom: 15px;" placeholder="登录密码" type="password" v-model="formData.password"></el-input>
              <el-input style="margin-bottom: 15px;" placeholder="确认密码" type="password" v-model="formData.confirm"></el-input>
              <el-input style="margin-bottom: 15px;" placeholder="邮箱地址" v-model="formData.email"></el-input>
          </el-col>
          <el-col :span="10">
            <el-input placeholder="验证码" v-model="formData.captcha" style="width: calc(100% - 80px);margin-right: 10px;"></el-input>
              <el-button :loading="sending" :disabled="submitting" @click="handleGetCaptcha">获取</el-button>
          </el-col>
        </el-row>
        <el-form-item>
          <el-button :loading="submitting" :disabled="sending" style="background: rgb(18, 180, 139);width: 50%;color: aliceblue;" @click="handleSubmit">立即注册<el-icon size="20"><Right /></el-icon></el-button>
        </el-form-item>
        
      </el-form>
      </div>


      <!-- 右侧 -->
       <div style="height: 350px; width: 1;margin: 50px 10px;">
        <h2 style="color: #222;">注册账号后可以享受更多权益</h2>
        <p style="color: #7a7a7a;" >最好的医疗咨询和自我诊断健康中心，为您提供自我诊断、疾病百科、最新资讯等优质内容，欢迎您的体验！</p>
        <p style="color: #7a7a7a;" >智慧医药您提供疾病查询、常见疾病大全，帮您全面了解疾病病因症状、检查治疗、饮食护理等信息，是您疾病查询的好帮手。</p>
        <p style="color: #7a7a7a;" ><strong>CALL: 8888 6666</strong></p>
       </div>

    </div>
  </div>
</template>

<script setup>
import {ref,reactive} from 'vue'
import {ElMessage} from 'element-plus'
import { useRouter } from 'vue-router'
import axios from 'axios'

const router = useRouter()
const api = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL || 'http://127.0.0.1:19999', timeout: 60000 })
const sending = ref(false)
const submitting = ref(false)
const verification = ref(null)

const formData = reactive({
  username: '',
  password: '',
  email: '',
  captcha:'',
  confirm: '',
})


const formRef = ref(null)

const handleGetCaptcha = async () => {
  if (sending.value || submitting.value) return
  const email = formData.email.trim()
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) return ElMessage.error('请填写有效邮箱')
  sending.value = true
  try {
    const { data } = await api.post('/user/sendEmailCode', null, { params: { email } })
    if (data.code !== 200 || !data.data?.key) throw new Error()
    verification.value = { email, key: data.data.key }
    formData.captcha = ''
    ElMessage.success('验证码已发送，请查收邮件')
  } catch {
    ElMessage.error('发送失败，请检查邮箱及邮件服务配置')
  } finally {
    sending.value = false
  }
}

const handleSubmit = async () => {
  if (sending.value || submitting.value) return
  const userAccount = formData.username.trim()
  const userEmail = formData.email.trim()
  if (!userAccount || !formData.password.trim()) return ElMessage.error('请输入账号和密码')
  if (formData.password !== formData.confirm) return ElMessage.error('两次密码不一致')
  if (verification.value?.email !== userEmail || !formData.captcha.trim()) {
    return ElMessage.error('请获取并输入当前邮箱的验证码')
  }
  submitting.value = true
  try {
    const { data } = await api.post('/user/register', {
      userAccount, userEmail, userPwd: formData.password, userPwds: formData.confirm,
      key: verification.value.key, code: formData.captcha.trim()
    })
    if (data.code !== 200 || !data.data?.id) throw new Error()
    ElMessage.success('注册成功，请登录')
    await router.push('/login')
  } catch {
    ElMessage.error('注册失败，请检查账号和验证码后重试')
  } finally {
    submitting.value = false
  }
}

</script>

<style scoped>
h2 {
  font-size: 24px;
  margin-bottom: 10px;
}

p {
  margin-bottom: 10px;
}

.el-button--success {
  width: 100%;
}
</style>
