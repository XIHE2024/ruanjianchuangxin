import React,{useId} from 'react'
export default function Crystal({kind}){
 const id='x'+useId().replace(/[^a-z0-9]/gi,'')
 const [c,l,b]=({find:['#3655eb','#8ad7ff','#2850a8'],reply:['#059585','#79efd2','#0f8276'],compare:['#ec7319','#ffd696','#bf591e'],plan:['#8845de','#e9b6ff','#7633ca']})[kind]
 const ref=n=>'url(#'+id+n+')'
 return <svg className="crystal" viewBox="0 0 112 92" fill="none" aria-hidden="true">
  <defs>
   <linearGradient id={id+1} x2=".6" y2="1"><stop stopColor={l}/><stop offset=".46" stopColor={c}/><stop offset="1" stopColor={b}/></linearGradient>
   <linearGradient id={id+2} x1=".1" y1="0" x2=".9" y2=".9"><stop stopColor="white" stopOpacity=".98"/><stop offset=".55" stopColor={l} stopOpacity=".78"/><stop offset="1" stopColor={c} stopOpacity=".92"/></linearGradient>
   <linearGradient id={id+3} x2="1" y2="1"><stop stopColor="white"/><stop offset="1" stopColor="white" stopOpacity=".1"/></linearGradient>
  </defs>
  {kind==='find'&&<g>
   <g transform="rotate(-10 47 42)"><rect x="14" y="15" width="62" height="52" rx="14" fill={ref(1)} stroke={ref(3)} strokeWidth="2"/>
   <path d="M19 54 34 37Q37 34 40 37L50 47 58 39 73 55Q71 63 64 63H28Q20 62 19 54Z" fill="white" opacity=".65"/><circle cx="56" cy="29" r="6" fill="#fff"/></g>
   <path d="m79 59 15 15" stroke={b} strokeWidth="12" strokeLinecap="round"/><path d="m78 57 15 15" stroke={ref(2)} strokeWidth="9" strokeLinecap="round"/>
   <circle cx="65" cy="45" r="22" fill={ref(2)} stroke="white" strokeWidth="2.6"/><path d="M50 42Q53 31 64 30" stroke="#fff" strokeWidth="4" strokeLinecap="round"/></g>}
  {kind==='reply'&&<g>
   <g transform="rotate(10 67 39)"><path d="M52 13H77Q97 13 97 32V39Q97 50 89 55L91 67L77 59H52Q33 59 33 40V32Q33 13 52 13" fill={ref(1)} stroke={ref(3)} strokeWidth="2"/></g>
   <g transform="rotate(-9 47 50)"><path d="M36 26H54Q78 26 78 48V51Q78 72 56 72H37L20 80L23 67Q13 62 13 49Q13 26 36 26Z" fill={ref(2)} stroke={ref(3)} strokeWidth="2.5"/>
   {[30,45,60].map(x=><circle key={x} cx={x} cy="49" r="4.3" fill="#fff"/>)}</g></g>}
  {kind==='compare'&&<g transform="rotate(9 57 47)"><rect x="42" y="20" width="51" height="53" rx="11" fill={ref(1)}/><path d="M54 32V21a13 13 0 0 1 26 0v11" stroke={b} strokeWidth="5" strokeLinecap="round"/>
   <g transform="rotate(-19 40 50)"><path d="M17 35Q18 28 26 28H62Q70 28 71 35L75 69Q75 78 66 78H20Q10 78 11 68Z" fill={ref(2)} stroke={ref(3)} strokeWidth="2.4"/><path d="M30 38V27a13 13 0 0 1 26 0v11" stroke="#fff" strokeWidth="5" strokeLinecap="round"/><path d="M34 56 41 63 55 48" stroke="white" strokeWidth="5" strokeLinecap="round" strokeLinejoin="round"/></g></g>}
  {kind==='plan'&&<g><path d="M11 38 37 28 67 40 91 29 101 68 73 80 40 70 8 81Z" fill={ref(2)} stroke={ref(3)} strokeWidth="2"/>
   <path d="m37 28 3 42 33 10-6-40Z" fill={c} opacity=".38"/><path d="M18 65q10-18 25-9t36 6" stroke="white" strokeWidth="3" strokeDasharray="4 5" strokeLinecap="round"/>
   <path fillRule="evenodd" d="M42 28a23 23 0 1 1 46 0Q88 44 66 64Q42 45 42 28ZM55 28a10 10 0 1 0 20 0 10 10 0 0 0-20 0Z" fill={ref(1)} stroke={ref(3)} strokeWidth="2"/><path d="M49 24Q52 14 61 13" stroke="white" opacity=".75" strokeWidth="3" strokeLinecap="round"/></g>}
 </svg>
}
