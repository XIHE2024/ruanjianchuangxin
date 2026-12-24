export function reception({offline,problem,mobile,enabled,android,granted,linked,health,phone}){
 if(offline)return ['未连接','忆瞳服务未连接']
 if(problem)return ['需要处理',problem]
 if(mobile&&android&&(!granted||!linked))return ['需要处理','请恢复 Android 通知权限或重新绑定']
 if(mobile&&phone&&health?.online!==true){
  if(!health)return ['检查中','正在检查系统监听状态']
  if(health.recovering)return ['重连中','正在等待系统重新连接通知监听服务']
  return ['已断开','通知监听已断开，请点「微信」检查并重连']
 }
 return [enabled?'接收中':android&&!granted?'未授权':android?'待绑定':'未开启','']
}
