from pathlib import Path
import sys
modules,transforms=map(Path,sys.argv[1:])
include=set("""androidx.hilt org.robolectric org.ow2.asm org.bouncycastle org.conscrypt org.hamcrest junit javax.annotation com.google.guava com.google.errorprone com.google.code.findbugs com.google.j2objc com.google.auto.value org.checkerframework org.apache.commons commons-io commons-codec commons-logging org.apache.httpcomponents com.almworks.sqlite4java org.jetbrains org.jetbrains.kotlinx com.google.dagger androidx.annotation androidx.collection androidx.lifecycle androidx.arch.core androidx.concurrent org.jspecify com.google.protobuf org.slf4j org.yaml org.objenesis org.apache.maven org.apache.maven.wagon org.codehaus.plexus org.jetbrains.kotlin""".split())
paths={}
for group in sorted(include):
    for p in sorted((modules/group).glob('*/*/*/*.jar')):
        a=p.parents[2].name
        if group=='org.jetbrains.kotlin' and a!='kotlin-reflect':continue
        if group=='org.jetbrains.kotlinx' and a.startswith('kotlinx-coroutines-core'):continue
        if group=='com.google.dagger' and a not in ('dagger','hilt-core'):continue
        if any(s in p.name for s in ('-sources','-javadoc')):continue
        paths[group+':'+a]=str(p)
for p in sorted(transforms.glob('*/transformed/*/jars/classes.jar')):
    name=p.parents[1].name
    if name.startswith('jetified-'):name=name[9:]
    paths['aar:'+name]=str(p)
print(':'.join(paths.values()))
