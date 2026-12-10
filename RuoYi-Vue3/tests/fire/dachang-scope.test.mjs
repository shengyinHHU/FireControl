import test from 'node:test'
import assert from 'node:assert/strict'
import { isInDachang, isInAlarmScope, geometryCovers } from '../../src/api/fire/dachangScope.js'
import { fireAlarmPoints } from '../../src/api/fire/rules.js'
test('grid geometry excludes northern points and missing coordinates', () => {
 assert.equal(isInDachang({lng:118.777719,lat:32.265056}),false)
 assert.equal(isInDachang({lng:118.75163,lat:32.212305}),true)
 assert.equal(isInDachang({lng:null,lat:32.23}),false)
 assert.equal(isInDachang({lng:' ',lat:32.23}),false)
})

test('119 Xuyao incident follows backend inclusion through list and map; device scope is preserved', () => {
 const incident = {id:'119:5620',sourceCode:'119',lng:118.73131816,lat:32.21127354}
 assert.equal(isInDachang(incident),false)
 const visible = [incident].filter(isInAlarmScope)
 assert.deepEqual(visible,[incident])
 assert.deepEqual(fireAlarmPoints(visible,[]).filter(isInAlarmScope),[incident])
 assert.equal(isInAlarmScope({...incident,sourceCode:'device'}),false)
 assert.equal(isInAlarmScope({sourceCode:'device',lng:118.75163,lat:32.212305}),true)
})

test('returned 119 rows remain list-visible without coordinates; map only plots valid positions', () => {
 const incident = {id:'119:missing',sourceCode:'119',lng:null,lat:null}
 assert.equal(isInAlarmScope(incident),true)
 assert.deepEqual(fireAlarmPoints([incident],[]),[])
 assert.equal(isInAlarmScope(null),false)
})
test('polygon holes, disjoint pieces and boundary points are respected', () => {
 const g={type:'MultiPolygon',coordinates:[[[[0,0],[4,0],[4,4],[0,4],[0,0]],[[1,1],[2,1],[2,2],[1,2],[1,1]]],[[[6,0],[7,0],[7,1],[6,1],[6,0]]]]}
 assert.equal(geometryCovers(g,.5,.5),true)
 assert.equal(geometryCovers(g,1.5,1.5),false)
 assert.equal(geometryCovers(g,5,.5),false)
 assert.equal(geometryCovers(g,6.5,.5),true)
 assert.equal(geometryCovers(g,0,2),true)
})
