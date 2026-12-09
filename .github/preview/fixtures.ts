// CI-only: replaces publishedArticles() in the preview build so layouts can be screenshotted without database access.
import type { PublishedArticle } from './editorial';
const T: [string,string,string,string,string|null,string|null][] = [
 ['news','Samsung Reportedly Tests Two Hybrid Titanium-Aluminum Frames for Galaxy S28 and Fold 9','Schrödinger Intel','Two frame designs are under test, one aluminum-based and one titanium-based.','reported','https://picsum.photos/seed/pf1/1600/900'],
 ['leaks','Samsung Galaxy A58 specifications','Aizen','','reported','https://picsum.photos/seed/pf2/1200/800'],
 ['reports','MacBook OLED or Not? Apple\'s First OLED MacBook Pro Is Here, but Only One Model Has It','MAHI','The OLED MacBook Pro is on sale from $2,899.','reported','https://broken.invalid/blocked.jpg'],
 ['leaks','Snapdragon 8 Elite Extreme Gen 7. An upgrade or not?','Aizen','','rumor',null],
 ['news','The SM8845 pro is a real pro or just a name change','Aizen','A midrange Qualcomm chip may carry a pro name without clock changes.','confirmed','https://picsum.photos/seed/pf4/1200/800'],
 ['leaks','Samsung Exynos 2800 \'Vanguard\': The Custom CPU and GPU Era Could Begin With a Much Bigger Architectural Shift','Chris James','Expected shift toward custom CPU and GPU designs.','rumor',null],
 ['analysis','PROLED XDR macbook pro - 2 week review','Chris James','A two-week first-hand review.',null,null],
 ['reports','Galaxy S27 Pro & Ultra Hands-On Dummy Units: Why Are There Still Four Camera Rings?','Chris James','Dummy units show a camera plateau with four cutouts.','reported','https://picsum.photos/seed/pf7/1600/1000'],
 ['leaks','Why Samsung May Be Keeping Exynos 2700 Out of the Galaxy S27 Ultra','Chris James','Estimates about a 70% chance of an Exynos-free S27 Ultra.','reported',null],
 ['reports','Samsung May Skip Galaxy Watch in 2027 as MX Division Shifts Focus to Profitability','MAHI','A two-year cycle may replace the yearly watch.','rumor',null],
 ['news','Tipster Claims Snapdragon 8 Elite Extreme Gen 6 Now Costs Less Than MediaTek\'s Dimensity 9600 Pro','MAHI','Vivo is weighing chips for its X Fold 7.','confirmed',null],
 ['news','Exynos 2700 makes its first public geekbench debut in Galaxy S27 Pro','Schrödinger Intel','Exynos 2700 appears on model SM-S957B.','confirmed','https://picsum.photos/seed/pf11/1200/800'],
 ['analysis','The Smartphone Camera War Has Moved Beyond Megapixels','Chris James','Competition is shifting to the imaging pipeline.',null,null],
 ['reports','Galaxy OS vs One UI: Why Samsung Is Rebuilding Its Software From the Ground Up','Schrödinger Intel','A rebuild on a new AOSP base, designed around proactive AI.','reported',null],
];
const all: PublishedArticle[] = T.map(([section,title,byline,summary,confidence,img],i)=>{
 const slug=title.toLowerCase().replace(/[^a-z0-9]+/g,'-').replace(/^-|-$/g,'').slice(0,60);
 const d=new Date(Date.UTC(2026,11,9-i,9)).toISOString();
 const para={type:'paragraph',text:'This is preview body text for layout checks. It runs long enough to show how a paragraph of real reporting reads in the new article column, including line length, spacing and the rhythm between paragraphs.'};
 return {id:String(i+1),canonical_path:`/${section}/${slug}`,published_at:d,updated_at:d,withdrawn:false,withdrawal_note:null,title,byline,section,summary,confidence,
  blocks:[...(img?[{type:'image',url:img,alt:'',caption:'Preview image'}]:[]),para,{type:'heading',level:2,text:'Why it matters'},para,{type:'quote',text:'A pull quote shows how emphasis looks.'},para] as never,
  sources:[{label:'Example source',url:'https://example.com'}] as never,correction_note:'',card_image:img?{url:img,alt:''}:null} as PublishedArticle;
});
export async function publishedArticles(path:string|null=null,_offset=0,section:string|null=null){
 let list=all;if(path)list=all.filter(a=>a.canonical_path===path);if(section)list=list.filter(a=>a.section===section);
 return {articles:list,unavailable:false};
}
