import { env, waitUntil } from 'cloudflare:workers';
import { createClient } from '@supabase/supabase-js';
import { settings } from './supabase';
import type { PublishedArticle } from './editorial';
import type { Bucket } from './media-serve';
import { keepStories, keptStories } from './story-backup';
export async function publishedArticles(path:string|null=null,offset=0,section:string|null=null):Promise<{articles:PublishedArticle[];unavailable:boolean}> {
 const config=settings();if(!config)return {articles:[],unavailable:true};
 const bucket=env.MEDIA as Bucket|undefined;
 // Public projection uses a fresh anonymous client: no reader session or private Studio data.
 const client=createClient(config.url,config.key,{auth:{persistSession:false,autoRefreshToken:false,detectSessionInUrl:false}});
 const {data,error}=await client.rpc('public_articles',{p_path:path,p_offset:offset,p_section:section});
 if(error){const kept=await keptStories(bucket,path,offset,section);return {articles:kept??[],unavailable:!kept};}
 const articles=data as PublishedArticle[];
 keepStories(bucket,path,offset,section,articles,waitUntil);
 return {articles,unavailable:false};
}
