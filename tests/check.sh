set -eu
mkdir -p out/test
java -jar .deps/ecj.jar -proc:none -17 -cp yaml.jar:.deps/json.jar -d out/test src/cn/flow/app/{Profile,Policy}.java tests/Check.java
for i in 1 0; do
 java -cp out/test:yaml.jar:.deps/json.jar cn.flow.app.Check "$i" > out/test/config.yaml
 .deps/mih -t -d "$PWD/out/test"
done
