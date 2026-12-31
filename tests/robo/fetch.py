from concurrent.futures import ThreadPoolExecutor
import xml.etree.ElementTree as ET,subprocess as sp,os,zipfile
from pathlib import Path
Path('libs').mkdir(exist_ok=True)
def grab(job):
 g,a,v,t=job
 base='https://dl.google.com/dl/android/maven2/' if g.startswith('androidx') else 'https://repo.maven.apache.org/maven2/'
 url=base+g.replace('.','/')+'/'+a+'/'+v+'/'+a+'-'+v+'.'
 target=Path('libs' if a!='android-all-instrumented' else '.')/(a+'-'+v+'.jar')
 if not target.exists():
  if sp.call(['curl','--retry','2','-fsSL',url+t,'-o',str(target)+'.part']):print('failed',job,flush=True);return []
  if t=='aar':target.write_bytes(zipfile.ZipFile(str(target)+'.part').read('classes.jar'))
  else:os.rename(str(target)+'.part',target)
 if g!='org.robolectric' or a=='android-all-instrumented':return []
 root=ET.fromstring(sp.check_output(['curl','--retry','2','-fsSL',url+'pom']))
 result=[]
 for n in root.findall('{*}dependencies/{*}dependency'):
  get=lambda k:n.findtext('{*}'+k)
  if get('scope')!='test':result.append((get('groupId'),get('artifactId'),get('version'),get('type') or 'jar'))
 return result
jobs=set([('org.robolectric','android-all-instrumented',v,'jar') for v in ['11-robolectric-6757853-i7','15-robolectric-12650502-i7']])
jobs.update([('org.robolectric',n,'4.14.1','jar') for n in 'robolectric pluginapi junit annotations resources sandbox utils utils-reflector plugins-maven-dependency-resolver shadows-framework shadowapi'.split()])
jobs.update([('junit','junit','4.13.2','jar'),('org.hamcrest','hamcrest-core','1.3','jar'),('com.google.guava','failureaccess','1.0.2','jar'),('org.ow2.asm','asm-tree','9.7.1','jar')])
done=set()
with ThreadPoolExecutor(12) as pool:
 while jobs:
  done.update(jobs)
  jobs=set(tuple(d) for l in pool.map(grab,jobs) for d in l)-done
