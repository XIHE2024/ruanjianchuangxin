// Only preselect a unique task with a matching subject and date/time.
// The user always sees the target and must confirm the change.
export function matchChange(draft,tasks,suggestion,fmt,isoTime){
 const prev=draft.previousAt?new Date(draft.previousAt):null
 if(prev&&!Number.isFinite(+prev))return null
 const day=prev?fmt(prev):suggestion.day
 const clean=s=>s.replace(/[@我的是开\s，,。]/g,'')
 const subject=clean(draft.title)
 if(subject.length<2)return null
 const matches=tasks.filter(t=>{
  if(t.done||t.day!==day||prev&&t.clock!==isoTime(prev))return false
  const title=clean(t.title)
  return title.length>=2&&(title.includes(subject)||subject.includes(title))
 })
 return matches.length===1?matches[0]:null
}
